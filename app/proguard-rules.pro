# Add project specific ProGuard / R8 Full Mode rules here.
# Strongly hardens release & compact builds against reverse engineering and decompilation.

# Aggressive obfuscation & bytecode optimization
-optimizationpasses 5
-allowaccessmodification
-overloadaggressively
-mergeinterfacesaggressively
-repackageclasses 'o'
-renamesourcefileattribute ""

# Preserve only necessary generic signatures & nesting metadata (strip SourceFile & LineNumberTable)
-keepattributes Signature,InnerClasses,EnclosingMethod

# Strip all Android Log & internal Logger calls in R8-minified builds
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
    public static int i(...);
    public static int w(...);
    public static int e(...);
    public static int wtf(...);
}
-assumenosideeffects class com.example.util.Logger {
    public static void d(...);
    public static void i(...);
    public static void w(...);
    public static void e(...);
}

# Room Database: keep generated _Impl classes and Database constructors while allowing entity/DAO obfuscation
-keep class * extends androidx.room.RoomDatabase {
    <init>();
}
-keep class * extends androidx.room.RoomDatabase$Callback
-keep class com.example.data.local.*_Impl { *; }

# Keep @Keep and Enum values/valueOf required at runtime
-keepclassmembers,allowoptimization enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}
-keep @androidx.annotation.Keep class * { *; }
-keepclassmembers class * {
    @androidx.annotation.Keep *;
}

# Preserve AndroidManifest entry-point classes & default constructors only (allow field/helper obfuscation)
-keep class com.example.NearTalkApplication {
    <init>();
}
-keep class com.example.MainActivity {
    <init>();
}
-keep class com.example.ui.screens.IncomingCallActivity {
    <init>();
}
-keep class com.example.service.BluetoothService {
    <init>();
}
-keep class com.example.service.ActiveCallService {
    <init>();
}
-keep class com.example.service.WalkieService {
    <init>();
}
-keep class com.example.service.CallNotificationReceiver {
    <init>();
}

# Preserve ViewModel constructors, DataStore & Coroutines
-keep class * extends androidx.lifecycle.ViewModel {
    <init>(...);
}
-keep class androidx.datastore.** { *; }
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}
-dontwarn kotlinx.coroutines.**

# Preserve kotlinx.serialization metadata where used
-keepattributes *Annotation*
-keepclassmembers class kotlinx.serialization.json.** { *; }
-dontwarn kotlinx.serialization.**

# Preserve osmdroid offline map tile & view classes
-keep class org.osmdroid.** { *; }
-dontwarn org.osmdroid.**

# Preserve Concentus Opus audio codec
-keep class io.github.jaredmdobson.concentus.** { *; }
-dontwarn io.github.jaredmdobson.concentus.**

# Preserve ML Kit, ZXing, CameraX & Google Play Services common warnings
-keep class androidx.camera.camera2.Camera2Config$DefaultProvider { *; }
-keep class * implements androidx.camera.core.CameraXConfig$Provider { *; }
-keep class com.google.zxing.** { *; }
-dontwarn com.google.mlkit.**
-dontwarn com.google.android.gms.**
-dontwarn javax.annotation.**
-dontwarn org.slf4j.**

# Preserve WebRTC native/JNI classes & Firebase Auth/Firestore reflection
-keep class org.webrtc.** { *; }
-dontwarn org.webrtc.**
-keep class com.example.online.*Doc { *; }
-keep class com.example.online.ReplyToPayload { *; }
-keep class com.example.online.LocalTranscript* { *; }
-dontwarn com.google.firebase.**

