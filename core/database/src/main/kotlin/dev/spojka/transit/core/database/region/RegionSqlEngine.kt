package dev.spojka.transit.core.database.region

import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import java.io.Closeable
import java.io.File

/**
 * Thin read-only cursor abstraction so RegionDao and RegionDatabaseManager execute natively
 * on Android's SQLiteDatabase.openDatabase(..., OPEN_READONLY) while remaining 100% unit-testable
 * on the JVM with sqlite-jdbc.
 */
interface SqlRowCursor : Closeable {
    fun moveToNext(): Boolean
    fun getString(index: Int): String?
    fun getInt(index: Int): Int
    fun getLong(index: Int): Long
    fun getDouble(index: Int): Double
    fun isNull(index: Int): Boolean
}

interface ReadOnlySqlDatabase : Closeable {
    val isOpen: Boolean
    fun rawQuery(sql: String, selectionArgs: Array<String> = emptyArray()): SqlRowCursor
}

interface ReadOnlySqlOpener {
    fun openReadOnly(dbFile: File): ReadOnlySqlDatabase
}

/**
 * Production Android implementation using native SQLiteDatabase.openDatabase(..., OPEN_READONLY | NO_LOCALIZED_COLLATORS).
 * Guarantees zero Room hash checks, prevents SQLiteException ("Failed to change locale") on Linux-built
 * prebuilt databases that lack an `android_metadata` table, and supports FTS4 + WITHOUT ROWID databases.
 */
object AndroidReadOnlySqlOpener : ReadOnlySqlOpener {
    override fun openReadOnly(dbFile: File): ReadOnlySqlDatabase {
        val db = SQLiteDatabase.openDatabase(
            dbFile.absolutePath,
            null,
            SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS,
        )
        return AndroidReadOnlySqlDatabase(db)
    }
}

private class AndroidReadOnlySqlDatabase(
    private val db: SQLiteDatabase,
) : ReadOnlySqlDatabase {
    override val isOpen: Boolean
        get() = db.isOpen

    override fun rawQuery(sql: String, selectionArgs: Array<String>): SqlRowCursor {
        val cursor = db.rawQuery(sql, if (selectionArgs.isEmpty()) null else selectionArgs)
        return AndroidSqlRowCursor(cursor)
    }

    override fun close() {
        if (db.isOpen) {
            db.close()
        }
    }
}

private class AndroidSqlRowCursor(
    private val cursor: Cursor,
) : SqlRowCursor {
    override fun moveToNext(): Boolean = cursor.moveToNext()
    override fun getString(index: Int): String? = if (cursor.isNull(index)) null else cursor.getString(index)
    override fun getInt(index: Int): Int = cursor.getInt(index)
    override fun getLong(index: Int): Long = cursor.getLong(index)
    override fun getDouble(index: Int): Double = cursor.getDouble(index)
    override fun isNull(index: Int): Boolean = cursor.isNull(index)
    override fun close() = cursor.close()
}
