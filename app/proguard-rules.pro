# Spoj Android release R8 / ProGuard keep rules
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod, Exceptions, RuntimeVisibleAnnotations

# App & domain models / DTOs / realtime / network
-keep class dev.spojka.transit.core.model.** { *; }
-keep class dev.spojka.transit.core.network.** { *; }
-keep class dev.spojka.transit.data.realtime.** { *; }

# Kotlinx Serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class dev.spojka.transit.**$$serializer { *; }
-keepclassmembers class dev.spojka.transit.** {
    *** Companion;
}
-keepclasseswithmembers class dev.spojka.transit.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Ktor / OkHttp / Okio
-dontwarn io.ktor.**
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-keep class io.ktor.** { *; }

# Room & SQLite
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class *
-keep @androidx.room.Dao interface *
-keepclassmembers class * extends androidx.room.RoomDatabase {
    <init>(...);
}

# Koin DI
-keep class org.koin.** { *; }
-keepclassmembers class * {
    @org.koin.core.annotation.* *;
}

# MapLibre Native Android SDK
-keep class org.maplibre.** { *; }
-dontwarn org.maplibre.**

# Jetpack Glance AppWidgets & WorkManager
-keep class androidx.glance.** { *; }
-keep class * extends androidx.glance.appwidget.GlanceAppWidgetReceiver
-keep class * extends androidx.glance.appwidget.action.ActionCallback
-keep class * extends androidx.work.CoroutineWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}
-keep class dev.spojka.transit.feature.search.CommuteWatchWorker { *; }
-keep class dev.spojka.transit.feature.search.TripCompanionService { *; }
-keep class dev.spojka.transit.feature.search.DepartureReminderReceiver { *; }
-keep class dev.spojka.transit.update.AppUpdateCheckWorker { *; }
-keep class dev.spojka.transit.data.gtfs.RegionAutoUpdateWorker { *; }
-keep class dev.spojka.transit.feature.widget.QuickCommuteTileService { *; }
-keep class dev.spojka.transit.billing.** { *; }

# Google Play Billing Library (play flavor)
-keep class com.android.billingclient.** { *; }
-dontwarn com.android.billingclient.**
