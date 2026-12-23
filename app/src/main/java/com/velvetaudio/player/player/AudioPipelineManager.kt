package com.velvetaudio.player.player

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.os.Build
import com.velvetaudio.player.data.local.prefs.BitPerfectMode
import com.velvetaudio.player.util.AppLogger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

enum class AudioRouteCategory(val label: String) {
    USB_DAC("USB DAC"),
    WIRED("Wired Output"),
    BLUETOOTH("Bluetooth Audio"),
    HDMI("HDMI / Optical"),
    SPEAKER("Built-in Speaker")
}

data class AudioPipelineSnapshot(
    val routeCategory: AudioRouteCategory = AudioRouteCategory.SPEAKER,
    val deviceName: String = "Device Speaker",
    val deviceKey: String = "SPEAKER:Built-in Speaker",
    val bitDepthLabel: String = "32-bit Float DSP",
    val sampleRatesKhz: List<String> = listOf("48 kHz"),
    val directPlaybackSupported: Boolean = false,
    val supportsFloatOutput: Boolean = true,
    val supportsPcm24: Boolean = false,
    val sourceFormatLabel: String = "Standby",
    val sourceBitrateLabel: String = "--",
    val loudnessGainDb: Double? = null,
    val transportMode: String = "AudioTrack · Float32",
    val activeSourceLabel: String = "YouTube Music",
    val smartAlignmentNote: String? = null
)

class AudioPipelineManager(private val context: Context) {

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    @Volatile
    var preferredUsbDevice: AudioDeviceInfo? = null
        private set

    @Volatile
    private var lastPrecision32Bit: Boolean = true

    @Volatile
    private var lastBitPerfectMode: BitPerfectMode = BitPerfectMode.OFF

    private val _snapshot = MutableStateFlow(AudioPipelineSnapshot())
    val snapshot: StateFlow<AudioPipelineSnapshot> = _snapshot.asStateFlow()

    private val deviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
            refreshHardwareRoute()
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
            refreshHardwareRoute()
        }
    }

    init {
        refreshHardwareRoute()
        runCatching {
            audioManager?.registerAudioDeviceCallback(deviceCallback, null)
        }
    }

    fun updateUserAudioConfig(precision32Bit: Boolean, bitPerfectMode: BitPerfectMode) {
        lastPrecision32Bit = precision32Bit
        lastBitPerfectMode = bitPerfectMode
        refreshHardwareRoute()
    }

    @SuppressLint("InlinedApi")
    fun refreshHardwareRoute() {
        val manager = audioManager ?: return
        val outputs = manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).orEmpty()

        val usbDevice = outputs.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_USB_DEVICE ||
                it.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                it.type == AudioDeviceInfo.TYPE_USB_ACCESSORY
        }
        val wiredDevice = outputs.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                it.type == AudioDeviceInfo.TYPE_LINE_DIGITAL ||
                it.type == AudioDeviceInfo.TYPE_LINE_ANALOG
        }
        val btDevice = outputs.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                it.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                it.type == AudioDeviceInfo.TYPE_BLE_SPEAKER
        }
        val hdmiDevice = outputs.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_HDMI || it.type == AudioDeviceInfo.TYPE_HDMI_ARC
        }
        val speakerDevice = outputs.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
        }
        preferredUsbDevice = usbDevice

        val activeDevice = usbDevice ?: wiredDevice ?: btDevice ?: hdmiDevice ?: speakerDevice
        val category = when {
            usbDevice != null -> AudioRouteCategory.USB_DAC
            wiredDevice != null -> AudioRouteCategory.WIRED
            btDevice != null -> AudioRouteCategory.BLUETOOTH
            hdmiDevice != null -> AudioRouteCategory.HDMI
            else -> AudioRouteCategory.SPEAKER
        }

        val rawName = activeDevice?.productName?.toString()?.takeIf { it.isNotBlank() }
        val deviceName = when {
            usbDevice != null -> rawName?.let { "USB DAC · $it" } ?: "External USB DAC"
            wiredDevice != null -> rawName ?: "Wired Headphones"
            btDevice != null -> rawName?.let {
                val suffix = if (btDevice.type == AudioDeviceInfo.TYPE_BLE_HEADSET) "LE Audio" else "A2DP"
                "$it · $suffix"
            } ?: "Bluetooth Audio"
            hdmiDevice != null -> rawName ?: "HDMI Output"
            else -> "Built-in Speaker"
        }

        val sampleRates = activeDevice?.sampleRates
            ?.filter { it > 0 }
            ?.sorted()
            ?.distinct()
            ?.map { rate ->
                if (rate % 1000 == 0) "${rate / 1000} kHz"
                else String.format(Locale.US, "%.1f kHz", rate / 1000f)
            }
            ?.takeIf { it.isNotEmpty() }
            ?: listOf("48 kHz")

        val encodings = activeDevice?.encodings?.toSet().orEmpty()
        var directSupported = false
        var floatSupported = AudioFormat.ENCODING_PCM_FLOAT in encodings || Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP
        var pcm24Supported = AudioFormat.ENCODING_PCM_24BIT_PACKED in encodings

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build()
            val probeRate = activeDevice?.sampleRates?.maxOrNull()?.takeIf { it >= 44_100 } ?: 48_000
            val floatFmt = AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                .setSampleRate(probeRate)
                .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                .build()
            val pcm24Fmt = AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_24BIT_PACKED)
                .setSampleRate(probeRate)
                .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                .build()

            val floatMode = runCatching { AudioManager.getDirectPlaybackSupport(floatFmt, attrs) }
                .getOrDefault(AudioManager.DIRECT_PLAYBACK_NOT_SUPPORTED)
            val pcm24Mode = runCatching { AudioManager.getDirectPlaybackSupport(pcm24Fmt, attrs) }
                .getOrDefault(AudioManager.DIRECT_PLAYBACK_NOT_SUPPORTED)
            directSupported = floatMode != AudioManager.DIRECT_PLAYBACK_NOT_SUPPORTED ||
                pcm24Mode != AudioManager.DIRECT_PLAYBACK_NOT_SUPPORTED
            if (pcm24Mode != AudioManager.DIRECT_PLAYBACK_NOT_SUPPORTED) pcm24Supported = true
        }

        val transportLabel = when {
            lastBitPerfectMode != BitPerfectMode.OFF -> lastBitPerfectMode.title
            usbDevice != null && directSupported -> "USB Direct · Bit-Exact Capable"
            usbDevice != null && !lastPrecision32Bit -> "USB Audio · 16-bit PCM"
            usbDevice != null -> "USB Audio · 32-bit Float"
            !lastPrecision32Bit -> "AudioTrack · 16-bit PCM Mixer"
            directSupported -> "Direct Hardware HAL · 32-bit Float"
            else -> "AudioTrack · 32-bit Float Mixer"
        }

        val depthLabel = when {
            lastBitPerfectMode != BitPerfectMode.OFF -> "Bit-Perfect Pass-Through"
            !lastPrecision32Bit -> "16-bit PCM"
            usbDevice != null && pcm24Supported -> "24/32-bit Hi-Res"
            floatSupported -> "32-bit Float DSP"
            else -> "16-bit PCM"
        }

        val cleanKeyName = rawName?.trim()?.lowercase(Locale.ROOT)?.replace(Regex("\\s+"), "_")
            ?: category.name.lowercase(Locale.ROOT)
        val stableDeviceKey = "${category.name}:$cleanKeyName"

        val old = _snapshot.value
        val updated = old.copy(
            routeCategory = category,
            deviceName = deviceName,
            deviceKey = stableDeviceKey,
            bitDepthLabel = depthLabel,
            sampleRatesKhz = sampleRates,
            directPlaybackSupported = directSupported,
            supportsFloatOutput = floatSupported,
            supportsPcm24 = pcm24Supported,
            transportMode = transportLabel
        )
        _snapshot.value = updated
        if (old.deviceKey != updated.deviceKey || old.transportMode != updated.transportMode) {
            AppLogger.i(
                "AudioPipeline",
                "Route changed category=${updated.routeCategory} device='${updated.deviceName}' transport='${updated.transportMode}' direct=$directSupported float=$floatSupported pcm24=$pcm24Supported rates=${sampleRates.joinToString(",")}"
            )
        }
    }

    fun updateActiveStreamTelemetry(
        codecMime: String?,
        bitrateKbps: Int?,
        sampleRateHz: Int?,
        loudnessDb: Double?,
        isLocalHiRes: Boolean,
        sourceLabel: String = "YouTube Music",
        smartAlignmentNote: String? = _snapshot.value.smartAlignmentNote
    ) {
        val codecName = when {
            isLocalHiRes -> codecMime?.uppercase(Locale.ROOT) ?: "Lossless PCM"
            codecMime?.contains("opus", true) == true -> "Opus"
            codecMime?.contains("mp4", true) == true || codecMime?.contains("m4a", true) == true -> "AAC-LC"
            codecMime?.contains("flac", true) == true -> "FLAC"
            else -> "Hi-Res Stream"
        }
        val rateText = sampleRateHz?.takeIf { it > 0 }?.let {
            if (it % 1000 == 0) "${it / 1000} kHz"
            else String.format(Locale.US, "%.1f kHz", it / 1000f)
        } ?: "48 kHz"

        _snapshot.value = _snapshot.value.copy(
            sourceFormatLabel = "$codecName · $rateText",
            sourceBitrateLabel = bitrateKbps?.takeIf { it > 0 }?.let { "$it kbps" } ?: "Lossless",
            loudnessGainDb = loudnessDb,
            activeSourceLabel = sourceLabel,
            smartAlignmentNote = smartAlignmentNote
        )
    }

    fun updateAlignmentNote(note: String?) {
        _snapshot.value = _snapshot.value.copy(smartAlignmentNote = note)
    }

    fun release() {
        runCatching { audioManager?.unregisterAudioDeviceCallback(deviceCallback) }
    }
}
