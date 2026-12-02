# Keep JNI native signatures and descriptors invoked from native C++ layer (libavformat/libavcodec bridge)
-keepclasseswithmembernames,includedescriptorclasses class * {
    native <methods>;
}

# Keep classes/members explicitly annotated @Keep for JNI callbacks (FfmpegOpenResult, FfmpegProbeInfo, FfmpegStreamBridge)
-keep @androidx.annotation.Keep class com.sureshsoudararajan.yaazh.core.audio.ffmpeg.** {
    @androidx.annotation.Keep <methods>;
    <fields>;
    <init>(...);
}
-keepclassmembers class com.sureshsoudararajan.yaazh.core.audio.ffmpeg.FfmpegNativeBridge {
    native <methods>;
}

# Preserve Media3 optional FFmpeg extension class names if probed by reflection
-dontwarn androidx.media3.decoder.ffmpeg.**
