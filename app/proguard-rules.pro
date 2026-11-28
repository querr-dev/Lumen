# Keep sing-box native libbox classes & Go runtime bindings
-keep class io.nekohasekai.libbox.** { *; }
-keep class com.hiddify.core.libbox.** { *; }
-keep class go.** { *; }
-dontwarn go.**
-dontwarn com.hiddify.core.libbox.**

# Keep MainActivity and launcher aliases
-keep class app.querr.lumix.MainActivity { *; }

# Keep WorkManager worker and Hilt EntryPoint
-keep class app.querr.lumix.data.worker.SubscriptionSyncWorker { *; }
-keep interface app.querr.lumix.data.worker.SubscriptionSyncWorker$WorkerEntryPoint { *; }

# Keep theme models, auto-update manifest & TV sync payloads for release DataStore + JSON parsing
-keep class app.querr.lumix.core.update.** { *; }
-keep class app.querr.lumix.domain.model.LumixTheme { *; }
-keep class app.querr.lumix.domain.model.LumixTheme$Companion { *; }
-keep class app.querr.lumix.domain.model.LumixTheme$$serializer { *; }
-keep class app.querr.lumix.core.network.TvSyncPayload { *; }
-keep class app.querr.lumix.core.network.TvSyncPayload$Companion { *; }
-keep class app.querr.lumix.core.network.TvSyncPayload$$serializer { *; }

# Keep kotlinx.serialization generated serializers
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
