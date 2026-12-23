package com.velvetaudio.player.ui.components

import android.annotation.SuppressLint
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.LibraryAdd
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Logout
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.velvetaudio.player.data.local.prefs.UserSettings
import com.velvetaudio.player.data.remote.spotify.SpotifyCanvasClient
import com.velvetaudio.player.data.remote.spotify.SpotifyImportProgress
import com.velvetaudio.player.ui.theme.LocalArtworkPalette

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConnectedAccountsSheet(
    settings: UserSettings,
    isSyncingYt: Boolean,
    ytSyncStatus: String?,
    onDismiss: () -> Unit,
    onOpenYtSignIn: () -> Unit,
    onSyncYtLibrary: () -> Unit,
    onDisconnectYt: () -> Unit,
    onOpenSpotifyImport: () -> Unit,
    onOpenSpotifySignIn: () -> Unit = {},
    onDisconnectSpotify: () -> Unit = {},
    onConnectListenBrainz: (String, (Boolean, String) -> Unit) -> Unit = { _, cb -> cb(false, "Unavailable") },
    onDisconnectListenBrainz: () -> Unit = {},
    onConnectLastFm: (String, String, String, String, (Boolean, String) -> Unit) -> Unit = { _, _, _, _, cb -> cb(false, "Unavailable") },
    onDisconnectLastFm: () -> Unit = {}
) {
    val palette = LocalArtworkPalette.current
    var lbTokenInput by remember { mutableStateOf("") }
    var lbStatusMsg by remember { mutableStateOf<String?>(null) }
    var showLastFmInputs by remember { mutableStateOf(false) }
    var lfmKey by remember(settings.lastFmApiKey) { mutableStateOf(settings.lastFmApiKey.orEmpty()) }
    var lfmSecret by remember(settings.lastFmApiSecret) { mutableStateOf(settings.lastFmApiSecret.orEmpty()) }
    var lfmUser by remember(settings.lastFmUsername) { mutableStateOf(settings.lastFmUsername.orEmpty()) }
    var lfmPass by remember { mutableStateOf("") }
    var lfmStatusMsg by remember { mutableStateOf<String?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF121018),
        contentColor = Color.White
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text("Accounts & Library Sync", style = MaterialTheme.typography.titleLarge)

            // YouTube Music Account Card
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = Color.White.copy(alpha = 0.07f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ArtworkThumbnail(
                            artworkUrl = settings.ytAccountAvatarUrl,
                            contentDescription = "YouTube Music Account",
                            isCircular = true,
                            modifier = Modifier.size(46.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (settings.isYtConnected) {
                                    settings.ytAccountName ?: "YouTube Music Connected"
                                } else {
                                    "YouTube Music"
                                },
                                style = MaterialTheme.typography.titleMedium,
                                color = Color.White
                            )
                            Text(
                                text = if (settings.isYtConnected) {
                                    settings.ytAccountHandle ?: "Ready to sync playlists & likes"
                                } else {
                                    "Sign in to sync your playlists, liked songs & personalized Home feed"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color.White.copy(alpha = 0.68f),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (settings.isYtConnected) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = "Connected",
                                tint = palette.primaryAccent
                            )
                        }
                    }

                    if (!ytSyncStatus.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = ytSyncStatus,
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.primaryAccent
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    if (settings.isYtConnected) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = onSyncYtLibrary,
                                enabled = !isSyncingYt,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = palette.primaryAccent,
                                    contentColor = Color.Black
                                ),
                                modifier = Modifier.weight(1f)
                            ) {
                                if (isSyncingYt) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        color = Color.Black,
                                        strokeWidth = 2.dp
                                    )
                                } else {
                                    Icon(Icons.Rounded.CloudSync, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Sync Library", fontWeight = FontWeight.SemiBold)
                                }
                            }
                            OutlinedButton(onClick = onDisconnectYt) {
                                Icon(Icons.Rounded.Logout, contentDescription = "Disconnect", modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Sign Out")
                            }
                        }
                    } else {
                        Button(
                            onClick = {
                                onDismiss()
                                onOpenYtSignIn()
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = palette.primaryAccent,
                                contentColor = Color.Black
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.Link, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Connect YouTube Music Account", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            HorizontalDivider(color = Color.White.copy(alpha = 0.08f))

            // Spotify Account & Canvas Card
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = Color(0xFF1DB954).copy(alpha = 0.14f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ArtworkThumbnail(
                            artworkUrl = settings.spotifyAccountAvatarUrl,
                            contentDescription = "Spotify Account",
                            isCircular = true,
                            modifier = Modifier.size(44.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (settings.isSpotifyConnected) {
                                    settings.spotifyAccountName ?: "Spotify Connected"
                                } else {
                                    "Spotify Canvas"
                                },
                                style = MaterialTheme.typography.titleMedium,
                                color = Color.White
                            )
                            Text(
                                text = if (settings.isSpotifyConnected) {
                                    "Looping vertical Spotify Canvas video covers active"
                                } else {
                                    "Connect Spotify to play looping Canvas video covers"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color.White.copy(alpha = 0.72f),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (settings.isSpotifyConnected) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = "Connected",
                                tint = Color(0xFF1DB954)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    if (settings.isSpotifyConnected) {
                        OutlinedButton(
                            onClick = onDisconnectSpotify,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.Logout, contentDescription = "Disconnect", modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Disconnect Spotify")
                        }
                    } else {
                        Button(
                            onClick = {
                                onDismiss()
                                onOpenSpotifySignIn()
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFF1DB954),
                                contentColor = Color.Black
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.Link, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Connect Spotify Account", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            // Spotify Playlist Import Card
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = Color.White.copy(alpha = 0.06f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Import Spotify Playlist",
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White
                        )
                        Text(
                            text = "Paste any public Spotify playlist link and match tracks automatically",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White.copy(alpha = 0.72f)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Button(
                        onClick = {
                            onDismiss()
                            onOpenSpotifyImport()
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFF1DB954),
                            contentColor = Color.Black
                        )
                    ) {
                        Icon(Icons.Rounded.LibraryAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Import", fontWeight = FontWeight.Bold)
                    }
                }
            }

            HorizontalDivider(color = Color.White.copy(alpha = 0.08f))

            // ListenBrainz Scrobbling Card
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = Color(0xFF353070).copy(alpha = 0.25f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val lbConnected = !settings.listenBrainzToken.isNullOrBlank()
                    Text(
                        text = if (lbConnected) "ListenBrainz (${settings.listenBrainzUsername ?: "Connected"})" else "ListenBrainz Scrobbling",
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White
                    )
                    Text(
                        text = if (lbConnected) "Real-time Now Playing & play scrobbles active." else "Paste your ListenBrainz User Token from listenbrainz.org/settings.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.72f)
                    )
                    lbStatusMsg?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = palette.primaryAccent)
                    }
                    if (lbConnected) {
                        OutlinedButton(onClick = onDisconnectListenBrainz, modifier = Modifier.fillMaxWidth()) {
                            Text("Disconnect ListenBrainz")
                        }
                    } else {
                        OutlinedTextField(
                            value = lbTokenInput,
                            onValueChange = { lbTokenInput = it },
                            label = { Text("ListenBrainz User Token") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = {
                                onConnectListenBrainz(lbTokenInput) { _, msg ->
                                    lbStatusMsg = msg
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = palette.primaryAccent,
                                contentColor = Color.Black
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Validate & Connect", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            // Last.fm Scrobbling Card
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = Color(0xFFD51007).copy(alpha = 0.16f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val lfmConnected = !settings.lastFmSessionKey.isNullOrBlank()
                    Text(
                        text = if (lfmConnected) "Last.fm (${settings.lastFmUsername ?: "Connected"})" else "Last.fm Scrobbling",
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White
                    )
                    Text(
                        text = if (lfmConnected) "Automatic Last.fm Now Playing & scrobbling active." else "Sign in with your Last.fm API Key, Secret & account credentials.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.72f)
                    )
                    lfmStatusMsg?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = palette.primaryAccent)
                    }
                    if (lfmConnected) {
                        OutlinedButton(onClick = onDisconnectLastFm, modifier = Modifier.fillMaxWidth()) {
                            Text("Sign Out Last.fm")
                        }
                    } else if (!showLastFmInputs) {
                        OutlinedButton(onClick = { showLastFmInputs = true }, modifier = Modifier.fillMaxWidth()) {
                            Text("Configure Last.fm Scrobbling")
                        }
                    } else {
                        OutlinedTextField(value = lfmKey, onValueChange = { lfmKey = it }, label = { Text("API Key") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = lfmSecret, onValueChange = { lfmSecret = it }, label = { Text("API Secret") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = lfmUser, onValueChange = { lfmUser = it }, label = { Text("Username") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = lfmPass, onValueChange = { lfmPass = it }, label = { Text("Password") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        Button(
                            onClick = {
                                onConnectLastFm(lfmKey, lfmSecret, lfmUser, lfmPass) { ok, msg ->
                                    lfmStatusMsg = msg
                                    if (ok) showLastFmInputs = false
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = palette.primaryAccent, contentColor = Color.Black),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Connect Last.fm", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun YouTubeSignInDialog(
    onDismiss: () -> Unit,
    onCookiesCaptured: (String) -> Unit
) {
    val palette = LocalArtworkPalette.current
    var currentUrl by remember { mutableStateOf("https://accounts.google.com/ServiceLogin?continue=https://music.youtube.com/") }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var capturedOnce by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose {
            runCatching {
                webViewRef?.stopLoading()
                webViewRef?.destroy()
                webViewRef = null
            }
        }
    }

    fun mergeDeduplicatedCookies(vararg cookieStrings: String): String {
        val map = LinkedHashMap<String, String>()
        // Earlier strings have higher priority (keep most specific music.youtube.com cookies first)
        cookieStrings.reversed().forEach { raw ->
            raw.split(";").forEach { part ->
                val idx = part.indexOf('=')
                if (idx > 0) {
                    val name = part.substring(0, idx).trim()
                    val value = part.substring(idx + 1).trim()
                    if (name.isNotBlank() && value.isNotBlank()) {
                        map[name] = value
                    }
                }
            }
        }
        return map.entries.joinToString("; ") { "${it.key}=${it.value}" }
    }

    fun checkAndCaptureCookies(forceOnMusicHost: Boolean = false) {
        if (capturedOnce) return
        val cm = CookieManager.getInstance()
        val ytMusicCookies = cm.getCookie("https://music.youtube.com").orEmpty()
        val ytCookies = cm.getCookie("https://www.youtube.com").orEmpty()
        val googleCookies = cm.getCookie("https://accounts.google.com").orEmpty()
        val merged = mergeDeduplicatedCookies(ytMusicCookies, ytCookies, googleCookies)
        val hasAuthTokens = ytMusicCookies.contains("SAPISID=") ||
            ytMusicCookies.contains("__Secure-3PAPISID=") ||
            ytCookies.contains("SAPISID=") ||
            ytCookies.contains("__Secure-3PAPISID=")

        if (hasAuthTokens && (forceOnMusicHost || currentUrl.startsWith("https://music.youtube.com"))) {
            capturedOnce = true
            cm.flush()
            onCookiesCaptured(merged)
        } else if (hasAuthTokens && currentUrl.contains("youtube.com")) {
            capturedOnce = true
            cm.flush()
            onCookiesCaptured(merged)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = Color(0xFF0A090E)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close", tint = Color.White)
                    }
                    Column(modifier = Modifier.weight(1f).padding(horizontal = 8.dp)) {
                        Text(
                            text = "Connect YouTube Music",
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White
                        )
                        Text(
                            text = currentUrl,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.55f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    TextButton(onClick = { checkAndCaptureCookies(forceOnMusicHost = true) }) {
                        Text("Sync Now", color = palette.primaryAccent, fontWeight = FontWeight.Bold)
                    }
                }

                AndroidView(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    factory = { context ->
                        val cookieManager = CookieManager.getInstance()
                        cookieManager.setAcceptCookie(true)
                        WebView(context).apply {
                            cookieManager.setAcceptThirdPartyCookies(this, true)
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.userAgentString =
                                "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/137.0.0.0 Mobile Safari/537.36"
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(
                                    view: WebView?,
                                    request: WebResourceRequest?
                                ): Boolean = false

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    super.onPageFinished(view, url)
                                    if (!url.isNullOrBlank()) {
                                        currentUrl = url
                                        if (url.contains("music.youtube.com")) {
                                            checkAndCaptureCookies()
                                        }
                                    }
                                }
                            }
                            loadUrl("https://accounts.google.com/ServiceLogin?continue=https://music.youtube.com/")
                            webViewRef = this
                        }
                    }
                )
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun SpotifySignInDialog(
    onDismiss: () -> Unit,
    onSessionCaptured: (spDc: String, accessToken: String?, expiryMs: Long) -> Unit
) {
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    var currentUrl by remember { mutableStateOf("https://accounts.spotify.com/login?continue=https://open.spotify.com/") }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var capturedOnce by remember { mutableStateOf(false) }
    var capturedToken by remember { mutableStateOf<String?>(null) }
    var capturedExpiryMs by remember { mutableStateOf(0L) }

    DisposableEffect(Unit) {
        onDispose {
            runCatching {
                webViewRef?.stopLoading()
                webViewRef?.destroy()
                webViewRef = null
            }
        }
    }

    fun extractSpDcFromCookies(): String? {
        val cm = CookieManager.getInstance()
        val sources = listOf(
            cm.getCookie("https://open.spotify.com").orEmpty(),
            cm.getCookie("https://accounts.spotify.com").orEmpty(),
            cm.getCookie("https://.spotify.com").orEmpty()
        )
        for (raw in sources) {
            for (part in raw.split(";")) {
                val eq = part.indexOf('=')
                if (eq > 0 && part.substring(0, eq).trim() == "sp_dc") {
                    val value = part.substring(eq + 1).trim()
                    if (value.length > 16) return value
                }
            }
        }
        return null
    }

    fun tryFinalize(force: Boolean = false) {
        if (capturedOnce) return
        val spDc = extractSpDcFromCookies() ?: return
        val hasOpenSession = !capturedToken.isNullOrBlank() || currentUrl.contains("open.spotify.com")
        if (force || (hasOpenSession && !capturedToken.isNullOrBlank())) {
            capturedOnce = true
            CookieManager.getInstance().flush()
            onSessionCaptured(spDc, capturedToken, capturedExpiryMs)
        }
    }

    val jsBridge = remember {
        object {
            @JavascriptInterface
            fun onTokenFound(token: String?, expiryMs: Long) {
                val clean = token?.trim().orEmpty()
                if (clean.length > 20) {
                    mainHandler.post {
                        capturedToken = clean
                        capturedExpiryMs = if (expiryMs > System.currentTimeMillis()) expiryMs
                        else System.currentTimeMillis() + 50 * 60_000L
                        tryFinalize(force = false)
                    }
                }
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = Color(0xFF0A090E)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close", tint = Color.White)
                    }
                    Column(modifier = Modifier.weight(1f).padding(horizontal = 8.dp)) {
                        Text(
                            text = "Connect Spotify",
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White
                        )
                        Text(
                            text = currentUrl,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.55f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    TextButton(onClick = { tryFinalize(force = true) }) {
                        Text("Done", color = Color(0xFF1DB954), fontWeight = FontWeight.Bold)
                    }
                }

                AndroidView(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    factory = { context ->
                        val cookieManager = CookieManager.getInstance()
                        cookieManager.setAcceptCookie(true)
                        WebView(context).apply {
                            cookieManager.setAcceptThirdPartyCookies(this, true)
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.userAgentString =
                                "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/137.0.0.0 Mobile Safari/537.36"
                            addJavascriptInterface(jsBridge, "VelvetSpotifyBridge")
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(
                                    view: WebView?,
                                    request: WebResourceRequest?
                                ): Boolean = false

                                override fun shouldInterceptRequest(
                                    view: WebView?,
                                    request: WebResourceRequest?
                                ): WebResourceResponse? {
                                    val hdrs = request?.requestHeaders
                                    val auth = hdrs?.get("Authorization") ?: hdrs?.get("authorization")
                                    if (!auth.isNullOrBlank() && auth.startsWith("Bearer ", ignoreCase = true)) {
                                        val tok = auth.substringAfter("Bearer ").trim()
                                        if (tok.length > 40) {
                                            mainHandler.post {
                                                capturedToken = tok
                                                capturedExpiryMs = System.currentTimeMillis() + 45 * 60_000L
                                                tryFinalize(force = false)
                                            }
                                        }
                                    }
                                    return super.shouldInterceptRequest(view, request)
                                }

                                override fun onPageStarted(
                                    view: WebView?,
                                    url: String?,
                                    favicon: android.graphics.Bitmap?
                                ) {
                                    super.onPageStarted(view, url, favicon)
                                    view?.evaluateJavascript(SpotifyCanvasClient.SESSION_HOOK_JS, null)
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    super.onPageFinished(view, url)
                                    if (!url.isNullOrBlank()) {
                                        currentUrl = url
                                        if (url.contains("open.spotify.com")) {
                                            view?.evaluateJavascript(SpotifyCanvasClient.SESSION_READ_JS, null)
                                            mainHandler.postDelayed({ tryFinalize(force = true) }, 1_800L)
                                        }
                                    }
                                }
                            }
                            loadUrl("https://accounts.spotify.com/login?continue=https://open.spotify.com/")
                            webViewRef = this
                        }
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SpotifyImportSheet(
    progress: SpotifyImportProgress,
    onDismiss: () -> Unit,
    onStartImport: (String) -> Unit,
    onOpenImportedPlaylist: (Long) -> Unit
) {
    val palette = LocalArtworkPalette.current
    var playlistUrl by remember { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = { if (!progress.isImporting) onDismiss() },
        containerColor = Color(0xFF121018),
        contentColor = Color.White
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Import Spotify Playlist", style = MaterialTheme.typography.titleLarge)
            Text(
                text = "Paste any public Spotify playlist URL (e.g. https://open.spotify.com/playlist/...). VelvetAudio will parse the tracks and match them onto your library.",
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.7f)
            )

            OutlinedTextField(
                value = playlistUrl,
                onValueChange = { playlistUrl = it },
                placeholder = { Text("https://open.spotify.com/playlist/...") },
                singleLine = true,
                enabled = !progress.isImporting,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Color(0xFF1DB954),
                    unfocusedBorderColor = Color.White.copy(alpha = 0.16f),
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White
                ),
                modifier = Modifier.fillMaxWidth()
            )

            if (progress.isImporting) {
                val fraction = if (progress.totalCount > 0) {
                    (progress.matchedCount.toFloat() / progress.totalCount.toFloat()).coerceIn(0f, 1f)
                } else {
                    0f
                }
                Text(
                    text = if (progress.totalCount > 0) {
                        "Matching \"${progress.playlistTitle}\" (${progress.matchedCount}/${progress.totalCount})..."
                    } else {
                        "Fetching playlist metadata from Spotify..."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.primaryAccent
                )
                LinearProgressIndicator(
                    progress = { fraction },
                    modifier = Modifier.fillMaxWidth(),
                    color = Color(0xFF1DB954)
                )
            }

            if (!progress.errorMessage.isNullOrBlank()) {
                Text(
                    text = progress.errorMessage,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color(0xFFFF7B7B)
                )
            }

            if (progress.importedPlaylistId != null && !progress.isImporting) {
                Button(
                    onClick = {
                        onOpenImportedPlaylist(progress.importedPlaylistId)
                        onDismiss()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.primaryAccent,
                        contentColor = Color.Black
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Open \"${progress.playlistTitle}\" (${progress.matchedCount} tracks)",
                        fontWeight = FontWeight.Bold
                    )
                }
            } else {
                Button(
                    onClick = { onStartImport(playlistUrl) },
                    enabled = playlistUrl.isNotBlank() && !progress.isImporting,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF1DB954),
                        contentColor = Color.Black
                    ),
                    shape = CircleShape,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Start Import", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
