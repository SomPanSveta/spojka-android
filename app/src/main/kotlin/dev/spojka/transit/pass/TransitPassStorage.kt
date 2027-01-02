package dev.spojka.transit.pass

import android.content.Context
import android.content.SharedPreferences
import java.time.LocalDate
import java.util.UUID

interface TransitPassKeyValueStore {
    fun getString(key: String): String?
    fun putString(key: String, value: String)
    fun remove(key: String)
}

private class SharedPrefsTransitPassStore(
    private val prefs: SharedPreferences,
) : TransitPassKeyValueStore {
    override fun getString(key: String): String? = prefs.getString(key, null)

    override fun putString(key: String, value: String) {
        prefs.edit().putString(key, value).apply()
    }

    override fun remove(key: String) {
        prefs.edit().remove(key).apply()
    }
}

/**
 * Self-contained SharedPreferences-backed persistence for local transit passes
 * and per-pass notification deduplication. 100% offline, no Room migration required.
 */
class TransitPassStorage(
    private val store: TransitPassKeyValueStore,
) {
    constructor(context: Context) : this(
        SharedPrefsTransitPassStore(
            context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE),
        ),
    )

    fun getAll(): List<TransitPass> =
        TransitPassLogic.deserializePasses(store.getString(KEY_PASSES))

    fun upsert(pass: TransitPass): List<TransitPass> {
        val cleanName = pass.name.trim()
        if (cleanName.isEmpty()) return getAll()
        val cleanId = pass.id.trim().ifEmpty { UUID.randomUUID().toString() }
        val normalized = pass.copy(id = cleanId, name = cleanName)

        val current = getAll()
        val previous = current.firstOrNull { it.id == cleanId }
        val updated = TransitPassLogic.sortByExpiry(
            current.filterNot { it.id == cleanId } + normalized,
        )
        store.putString(KEY_PASSES, TransitPassLogic.serializePasses(updated))

        // If the pass was renewed / expiry date changed, allow future expiry notifications again.
        if (previous != null && previous.expiryDate != normalized.expiryDate) {
            store.remove(notifiedKey(cleanId))
        }
        return updated
    }

    fun delete(passId: String): List<TransitPass> {
        val updated = TransitPassLogic.sortByExpiry(getAll().filterNot { it.id == passId })
        store.putString(KEY_PASSES, TransitPassLogic.serializePasses(updated))
        store.remove(notifiedKey(passId))
        return updated
    }

    fun getLastNotifiedDate(passId: String): LocalDate? =
        store.getString(notifiedKey(passId))?.let { raw ->
            runCatching { LocalDate.parse(raw) }.getOrNull()
        }

    fun markNotified(passId: String, date: LocalDate) {
        store.putString(notifiedKey(passId), date.toString())
    }

    fun passesDueForNotification(today: LocalDate = LocalDate.now()): List<TransitPass> =
        getAll().filter { pass ->
            TransitPassLogic.shouldNotify(
                pass = pass,
                today = today,
                lastNotifiedDate = getLastNotifiedDate(pass.id),
            )
        }

    private fun notifiedKey(passId: String): String = "${KEY_NOTIFIED_PREFIX}$passId"

    companion object {
        const val PREFS_NAME = "spojka_transit_passes"
        private const val KEY_PASSES = "passes_v1"
        private const val KEY_NOTIFIED_PREFIX = "notified_date_"
    }
}
