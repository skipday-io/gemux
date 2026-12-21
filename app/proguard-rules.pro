# ProGuard / R8 rules for GEMUX (io.skipday.tgui)

-keepattributes *Annotation*
-keepattributes InnerClasses
-keepattributes EnclosingMethod
-keepattributes Signature

# Keep Compose runtime Composable functions
-keepclassmembers class * {
    @androidx.compose.runtime.Composable *;
}

# CRITICAL: Termux invokes CmdEntryPoint & TermuxBridge directly by class name via /system/bin/app_process,
# and libXlorie.so calls JNI callbacks on LorieView / CmdEntryPoint.
-keep class com.termux.x11.** { *; }
-keep class com.termux.terminal.** { *; }
-keep class io.skipday.tgui.** { *; }

# Keep @Keep annotated native callbacks
-keep class androidx.annotation.Keep
-keep @androidx.annotation.Keep class * { *; }
-keepclasseswithmembers class * {
    @androidx.annotation.Keep <methods>;
}
-keepclasseswithmembers class * {
    @androidx.annotation.Keep <fields>;
}

# Keep AIDL Binder interfaces
-keep class * implements android.os.IInterface { *; }
