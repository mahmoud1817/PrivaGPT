-keep class com.privagpt.mobile.shizuku.IPrivaUserService { *; }
-keep class com.privagpt.mobile.shizuku.IPrivaUserService$Stub { *; }
-keep class com.privagpt.mobile.shizuku.PrivaUserService { *; }
-keep class rikka.shizuku.** { *; }
-keep class com.llamatik.** { *; }
-keep class com.google.ai.edge.litertlm.** { *; }
-keep class com.privagpt.mobile.ai.common.** { *; }
-keep class com.privagpt.mobile.core.perception.** { *; }
-keep class com.privagpt.mobile.domain.tools.ToolParamSpec { *; }
-keep class com.privagpt.mobile.domain.tools.ToolParamSpec$* { *; }

-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod,RuntimeVisibleAnnotations
-keep,includedescriptorclasses class com.privagpt.mobile.**$$serializer { *; }
-keepclassmembers class com.privagpt.mobile.** {
    *** Companion;
}
-keepclassmembers class * {
    @kotlinx.serialization.Serializable <fields>;
}
-keepclassmembers class * extends androidx.room.RoomDatabase {
    <init>();
}

-dontwarn com.google.errorprone.annotations.**
-dontwarn android.hardware.input.InputManagerGlobal
-dontwarn android.content.IClipboard**
-dontwarn android.os.ServiceManager
-dontwarn org.bouncycastle.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**

# Optional Tesseract JNI class/member lookups. No classes in the default build.
-keep class com.googlecode.tesseract.android.** { *; }
-keep class com.googlecode.leptonica.android.** { *; }

# Kotlinx Serialization: preserve Companion.serializer() across all app @Serializable models
-keepclassmembers @kotlinx.serialization.Serializable class com.privagpt.mobile.** {
    public static ** Companion;
    <fields>;
}
-keepclassmembers class com.privagpt.mobile.**$Companion {
    kotlinx.serialization.KSerializer serializer(...);
}

# Room Entities, DAOs, and generated implementations
-keep @androidx.room.Entity class com.privagpt.mobile.** { *; }
-keep @androidx.room.Fts4 class com.privagpt.mobile.** { *; }
-keep interface com.privagpt.mobile.data.db.** { *; }

# Shizuku AIDL inner Proxy & Native Whisper / Llama JNI bridges
-keep class com.privagpt.mobile.shizuku.IPrivaUserService$Stub$* { *; }
-keep class com.privagpt.mobile.ai.speech.** { *; }
