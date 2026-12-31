package dev.spojka.transit.feature.widget

import android.content.Context
import dev.spojka.transit.core.database.meta.AppMetaDatabase
import dev.spojka.transit.core.database.meta.FavoriteStopDao
import dev.spojka.transit.core.database.meta.InstalledRegionDao
import dev.spojka.transit.core.database.meta.PinnedShortcutDao
import dev.spojka.transit.core.database.meta.UserPreferencesDao
import dev.spojka.transit.core.database.region.RegionDatabaseManager
import dev.spojka.transit.data.gtfs.RegionRegistry
import dev.spojka.transit.data.realtime.RealtimeRegistry
import org.koin.core.context.GlobalContext
import org.koin.dsl.module
import java.io.File

/**
 * Resolves widget & Quick Settings Tile dependencies from Koin when the host application has
 * initialized Koin, with safe lazy application-scoped fallbacks if a broadcast or tile callback
 * arrives before Koin starts.
 */
internal object WidgetServiceLocator {
    @Volatile
    private var fallbackMetaDb: AppMetaDatabase? = null

    @Volatile
    private var fallbackRegionDbManager: RegionDatabaseManager? = null

    @Volatile
    private var fallbackRegionRegistry: RegionRegistry? = null

    fun installedRegionDao(context: Context): InstalledRegionDao {
        GlobalContext.getOrNull()?.getOrNull<InstalledRegionDao>()?.let { return it }
        return metaDatabase(context).installedRegionDao()
    }

    fun favoriteStopDao(context: Context): FavoriteStopDao {
        GlobalContext.getOrNull()?.getOrNull<FavoriteStopDao>()?.let { return it }
        return metaDatabase(context).favoriteStopDao()
    }

    fun pinnedShortcutDao(context: Context): PinnedShortcutDao {
        GlobalContext.getOrNull()?.getOrNull<PinnedShortcutDao>()?.let { return it }
        return metaDatabase(context).pinnedShortcutDao()
    }

    fun userPreferencesDao(context: Context): UserPreferencesDao {
        GlobalContext.getOrNull()?.getOrNull<UserPreferencesDao>()?.let { return it }
        return metaDatabase(context).userPreferencesDao()
    }

    fun regionDatabaseManager(context: Context): RegionDatabaseManager {
        GlobalContext.getOrNull()?.getOrNull<RegionDatabaseManager>()?.let { return it }
        return fallbackRegionDbManager ?: synchronized(this) {
            fallbackRegionDbManager ?: RegionDatabaseManager(
                regionsDir = File(context.applicationContext.filesDir, "regions"),
            ).also { fallbackRegionDbManager = it }
        }
    }

    fun regionRegistry(): RegionRegistry {
        GlobalContext.getOrNull()?.getOrNull<RegionRegistry>()?.let { return it }
        return fallbackRegionRegistry ?: synchronized(this) {
            fallbackRegionRegistry ?: RegionRegistry().also { fallbackRegionRegistry = it }
        }
    }

    fun realtimeRegistryOrNull(): RealtimeRegistry? =
        GlobalContext.getOrNull()?.getOrNull<RealtimeRegistry>()

    fun dataLoader(context: Context): WidgetDataLoader {
        GlobalContext.getOrNull()?.getOrNull<WidgetDataLoader>()?.let { return it }
        val scheduleSource = RegionDatabaseWidgetScheduleSource(
            installedRegionDao = installedRegionDao(context),
            regionDatabaseManager = regionDatabaseManager(context),
            regionRegistry = regionRegistry(),
        )
        val realtimeSource = realtimeRegistryOrNull()?.let {
            RealtimeRegistryWidgetRealtimeSource(it)
        }
        return WidgetDataLoader(
            scheduleSource = scheduleSource,
            realtimeSource = realtimeSource,
        )
    }

    private fun metaDatabase(context: Context): AppMetaDatabase {
        GlobalContext.getOrNull()?.getOrNull<AppMetaDatabase>()?.let { return it }
        return fallbackMetaDb ?: synchronized(this) {
            fallbackMetaDb ?: AppMetaDatabase.create(context.applicationContext)
                .also { fallbackMetaDb = it }
        }
    }
}

/**
 * Koin module for wiring `:feature:widget` into the host app's Koin graph.
 */
val featureWidgetModule = module {
    single<WidgetScheduleSource> {
        RegionDatabaseWidgetScheduleSource(
            installedRegionDao = get(),
            regionDatabaseManager = get(),
            regionRegistry = get(),
        )
    }
    single<WidgetRealtimeSource> {
        RealtimeRegistryWidgetRealtimeSource(realtimeRegistry = get())
    }
    single {
        WidgetDataLoader(
            scheduleSource = get(),
            realtimeSource = get(),
        )
    }
}
