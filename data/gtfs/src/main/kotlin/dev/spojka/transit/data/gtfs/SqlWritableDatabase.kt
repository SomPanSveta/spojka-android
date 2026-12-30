package dev.spojka.transit.data.gtfs

import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteStatement
import java.io.Closeable
import java.io.File

/**
 * Writable SQLite statement abstraction for GtfsZipImporter so the exact same importer code
 * runs natively on Android SQLiteDatabase AND in pure JVM unit tests via sqlite-jdbc.
 */
interface SqlPreparedInsert : Closeable {
    fun clearBindings()
    fun bindString(index: Int, value: String)
    fun bindLong(index: Int, value: Long)
    fun bindDouble(index: Int, value: Double)
    fun bindNull(index: Int)
    fun executeInsert()
}

interface SqlWritableDatabase : Closeable {
    fun execSQL(sql: String)
    fun beginTransaction()
    fun setTransactionSuccessful()
    fun endTransaction()
    fun compileInsert(sql: String): SqlPreparedInsert
}

interface WritableSqlOpener {
    fun openOrCreate(dbFile: File): SqlWritableDatabase
}

object AndroidWritableSqlOpener : WritableSqlOpener {
    override fun openOrCreate(dbFile: File): SqlWritableDatabase {
        dbFile.parentFile?.mkdirs()
        val db = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        return AndroidSqlWritableDatabase(db)
    }
}

private class AndroidSqlWritableDatabase(
    private val db: SQLiteDatabase,
) : SqlWritableDatabase {
    override fun execSQL(sql: String) {
        if (sql.trimStart().startsWith("PRAGMA", ignoreCase = true)) {
            db.rawQuery(sql, null).use { it.moveToFirst() }
        } else {
            db.execSQL(sql)
        }
    }
    override fun beginTransaction() = db.beginTransaction()
    override fun setTransactionSuccessful() = db.setTransactionSuccessful()
    override fun endTransaction() = db.endTransaction()
    override fun compileInsert(sql: String): SqlPreparedInsert =
        AndroidSqlPreparedInsert(db.compileStatement(sql))

    override fun close() {
        if (db.isOpen) db.close()
    }
}

private class AndroidSqlPreparedInsert(
    private val stmt: SQLiteStatement,
) : SqlPreparedInsert {
    override fun clearBindings() = stmt.clearBindings()
    override fun bindString(index: Int, value: String) = stmt.bindString(index, value)
    override fun bindLong(index: Int, value: Long) = stmt.bindLong(index, value)
    override fun bindDouble(index: Int, value: Double) = stmt.bindDouble(index, value)
    override fun bindNull(index: Int) = stmt.bindNull(index)
    override fun executeInsert() {
        stmt.executeInsert()
    }

    override fun close() = stmt.close()
}
