# Project-specific R8/ProGuard rules for MeshLink.
# Note: Release builds currently keep isMinifyEnabled = false for v1.0.0.
# These rules protect serialization and packet models if minification is enabled later.

# Keep MeshPacket model and its kotlinx.serialization metadata/serializer.
-keepattributes *Annotation*, InnerClasses, EnclosingMethod, Signature
-keep class com.sudhakar.meshlink.routing.MeshPacket { *; }
-keepclassmembers class com.sudhakar.meshlink.routing.MeshPacket$Companion {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.sudhakar.meshlink.routing.MeshPacket$** { *; }

# Keep kotlinx.serialization runtime and generated serializer hooks.
-keep class kotlinx.serialization.** { *; }
-dontwarn kotlinx.serialization.**
-keepclassmembers class * {
    @kotlinx.serialization.Serializable <fields>;
    @kotlinx.serialization.SerialName <fields>;
}
-keep,includedescriptorclasses class com.sudhakar.meshlink.**$$serializer { *; }
-keepclassmembers class com.sudhakar.meshlink.** {
    *** Companion;
}
-keepclasseswithmembers class com.sudhakar.meshlink.**$Companion {
    kotlinx.serialization.KSerializer serializer(...);
}
