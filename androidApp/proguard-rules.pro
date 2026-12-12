# Release keeps for the minified Android build.
#
# The app crosses three reflection/serialization boundaries that R8
# cannot see statically:
#  1. kotlinx.serialization models in :core:domain and :shared
#     (serializers are reached reflectively by the JSON machinery).
#  2. Ktor client engines, located through META-INF/services and
#     instantiated by name.
#  3. Kotlin enums and coroutine dispatchers, which ship their own
#     consumer rules in their AARs; the keeps below only cover the
#     gaps those do not.
# Compose/Material3/Activity consumer rules come from their AARs.

-keepattributes Signature, InnerClasses, EnclosingMethod, RuntimeVisibleAnnotations, RuntimeVisibleParameterAnnotations, AnnotationDefault

# kotlinx.serialization: keep generated serializers, their
# descriptors and the Companion accessors they are reached through.
-keep,includedescriptorclasses class com.rotalex.videostudio.core.domain.**$$serializer { *; }
-keep,includedescriptorclasses class com.rotalex.videostudio.shared.**$$serializer { *; }
-keepclassmembers class com.rotalex.videostudio.core.domain.** {
    *** Companion;
}
-keepclassmembers class com.rotalex.videostudio.shared.** {
    *** Companion;
}
-keepclasseswithmembers class com.rotalex.videostudio.core.domain.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keepclasseswithmembers class com.rotalex.videostudio.shared.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Enum values are reached reflectively by serialization.
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# Ktor client: the CIO engine may be loaded via ServiceLoader.
-keep class io.ktor.client.engine.cio.** { *; }
-keep class io.ktor.client.engine.** implements io.ktor.client.HttpClientEngine { *; }

# kotlinx-coroutines: MainDispatcherFactory is service-loaded (the
# Android AAR keeps it too; this guards the core classes).
-keep class kotlinx.coroutines.android.AndroidDispatcherFactory { *; }
-keep class kotlinx.coroutines.internal.MainDispatcherFactory { *; }
