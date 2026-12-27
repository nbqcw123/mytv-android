# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.
#
# For more details, see
#   http://developer.android.com/guide/developing/tools/proguard.html

# If your project uses WebView with JS, uncomment the following
# and specify the fully qualified class name to the JavaScript interface
# class:
#-keepclassmembers class fqcn.of.javascript.interface.for.webview {
#   public *;
#}

# Uncomment this to preserve the line number information for
# debugging stack traces.
#-keepattributes SourceFile,LineNumberTable

# If you keep the line number information, uncomment this to
# hide the original source file name.
#-renamesourcefileattribute SourceFile

# Media3 FFmpeg 音频软解依赖类名/方法名反射：
# 1) DefaultRenderersFactory 按类名反射加载 FfmpegAudioRenderer；
# 2) libffmpegJNI.so 在 JNI_OnLoad 中按类名与方法签名查找 FfmpegAudioDecoder.growOutputBuffer
#    （签名引用 SimpleDecoderOutputBuffer）。
# 被 R8 改名会导致 FFmpeg 渲染器缺失或 JNI 加载失败，MP2/AC3 音轨无声。
-keep class androidx.media3.decoder.** { *; }
