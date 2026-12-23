-keep class org.mozilla.javascript.** { *; }
-keep class org.mozilla.classfile.ClassFileWriter
-dontwarn org.mozilla.javascript.tools.**
-dontwarn org.schabi.newpipe.extractor.**
-keep class com.velvetaudio.player.data.remote.innertube.** { *; }
-keepclassmembers class * {
    @kotlinx.serialization.SerialName <fields>;
}
