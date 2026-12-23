# Personal AI Release ProGuard / R8 Rules
# Preserves JNI bridges, Room schemas, serialization adapters, and readable crash stacks.

# Stack trace line numbers without exposing original source file names
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
-keepattributes Signature,InnerClasses,EnclosingMethod,*Annotation*

# Google AI Edge LiteRT-LM native JNI engine
-keep class com.google.ai.edge.litertlm.** { *; }
-dontwarn com.google.ai.edge.litertlm.**

# Room SQLite entities & DAOs
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class *
-keep class com.example.data.local.** { *; }

# Moshi JSON adapters
-keepclassmembers class * {
    @com.squareup.moshi.Json <fields>;
}
-keep @com.squareup.moshi.JsonClass class * { *; }

# Google Play Services Auth / Gmail OAuth AuthorizationClient
-keep class com.google.android.gms.auth.api.identity.** { *; }
-keep class com.google.android.gms.common.api.** { *; }
-dontwarn com.google.android.gms.**

# ML Kit on-device Text Recognition v2
-keep class com.google.mlkit.vision.** { *; }
-dontwarn com.google.mlkit.**

# PDFBox-Android font & resource loading
-keep class com.tom_roush.pdfbox.** { *; }
-keep class com.tom_roush.harmony.** { *; }
-dontwarn com.tom_roush.pdfbox.**
-dontwarn org.bouncycastle.**

# OkHttp / Okio optional runtime checks
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**
-dontwarn org.bouncycastle.**
