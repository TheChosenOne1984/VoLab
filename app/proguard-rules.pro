# kotlinx.serialization: keep generated serializers
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class kotlinx.serialization.json.** { kotlinx.serialization.KSerializer serializer(...); }
-keep,includedescriptorclasses class de.volab.app.**$$serializer { *; }
-keepclassmembers class de.volab.app.** { *** Companion; }
-keepclasseswithmembers class de.volab.app.** { kotlinx.serialization.KSerializer serializer(...); }

# Tink / protobuf-lite
-dontwarn com.google.errorprone.annotations.**
-dontwarn javax.annotation.**
-dontwarn com.google.api.client.**
-dontwarn org.joda.time.**

# Bouncy Castle: only Argon2 is used; silence optional JCA/LDAP references
-dontwarn org.bouncycastle.**
-dontwarn javax.naming.**

# OkHttp optional platforms
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.jsse.**
-dontwarn org.openjsse.**

# Never log: strip android.util.Log calls in release (defence in depth; the app does not log secrets anyway)
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
}

# ML Kit finds its components through the manifest and creates them by reflection (no-arg constructor). Without this
# rule R8 removes the constructors: text recognition fails and the QR scanner crashes in release builds only.
-keep class * implements com.google.firebase.components.ComponentRegistrar { public <init>(); }
