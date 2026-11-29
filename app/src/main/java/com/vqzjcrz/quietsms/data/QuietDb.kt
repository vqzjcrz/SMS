package com.vqzjcrz.quietsms.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/** App-private database: caught spam and MMS download state. */
class QuietDb private constructor(context: Context) : SQLiteOpenHelper(context, "quietsms.db", null, 1) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE spam(
                _id INTEGER PRIMARY KEY AUTOINCREMENT,
                kind TEXT NOT NULL, address TEXT NOT NULL, body TEXT NOT NULL DEFAULT '',
                date INTEGER NOT NULL, sub_id INTEGER NOT NULL DEFAULT -1,
                reason TEXT NOT NULL DEFAULT '', rule_id INTEGER, pdu_path TEXT,
                attachments INTEGER NOT NULL DEFAULT 0, seen INTEGER NOT NULL DEFAULT 0)""",
        )
        db.execSQL("CREATE TABLE mms_dl(mms_id INTEGER PRIMARY KEY, state INTEGER NOT NULL, attempts INTEGER NOT NULL DEFAULT 0, updated INTEGER NOT NULL DEFAULT 0)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    // ---------------- spam ----------------

    fun insertSpam(s: SpamItem): Long = writableDatabase.insert("spam", null, ContentValues().apply {
        put("kind", s.kind); put("address", s.address); put("body", s.body); put("date", s.date)
        put("sub_id", s.subId); put("reason", s.reason); s.ruleId?.let { put("rule_id", it) }
        s.pduPath?.let { put("pdu_path", it) }; put("attachments", s.attachments); put("seen", 0)
    })

    fun spam(): List<SpamItem> = readableDatabase.query("spam", null, null, null, null, null, "date DESC").use { c ->
        val out = ArrayList<SpamItem>()
        while (c.moveToNext()) {
            out += SpamItem(
                id = c.long("_id"), kind = c.str("kind"), address = c.str("address"), body = c.str("body"),
                date = c.long("date"), subId = c.int("sub_id"), reason = c.str("reason"),
                ruleId = c.getColumnIndex("rule_id").let { if (c.isNull(it)) null else c.getLong(it) },
                pduPath = c.getColumnIndex("pdu_path").let { if (c.isNull(it)) null else c.getString(it) },
                attachments = c.int("attachments"), seen = c.int("seen") == 1,
            )
        }
        out
    }

    fun unseenSpamCount(): Int = readableDatabase.rawQuery("SELECT COUNT(*) FROM spam WHERE seen = 0", null).use { c ->
        if (c.moveToFirst()) c.getInt(0) else 0
    }

    fun spamCountSince(since: Long): Int =
        readableDatabase.rawQuery("SELECT COUNT(*) FROM spam WHERE date >= ?", arrayOf(since.toString())).use { c ->
            if (c.moveToFirst()) c.getInt(0) else 0
        }

    fun markSpamSeen() {
        writableDatabase.execSQL("UPDATE spam SET seen = 1 WHERE seen = 0")
    }

    fun deleteSpam(id: Long) {
        writableDatabase.delete("spam", "_id=?", arrayOf(id.toString()))
    }

    fun spamOlderThan(cutoff: Long): List<SpamItem> = spam().filter { it.date < cutoff }

    // ---------------- MMS download state ----------------

    fun setDownloadState(mmsId: Long, state: Int, incrementAttempts: Boolean = false) {
        val db = writableDatabase
        val attempts = downloadAttempts(mmsId) + if (incrementAttempts) 1 else 0
        db.insertWithOnConflict("mms_dl", null, ContentValues().apply {
            put("mms_id", mmsId); put("state", state); put("attempts", attempts); put("updated", System.currentTimeMillis())
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun downloadAttempts(mmsId: Long): Int =
        readableDatabase.rawQuery("SELECT attempts FROM mms_dl WHERE mms_id = ?", arrayOf(mmsId.toString())).use { c ->
            if (c.moveToFirst()) c.getInt(0) else 0
        }

    fun downloadStates(): Map<Long, Int> = readableDatabase.rawQuery("SELECT mms_id, state FROM mms_dl", null).use { c ->
        val m = HashMap<Long, Int>()
        while (c.moveToNext()) m[c.getLong(0)] = c.getInt(1)
        m
    }

    fun clearDownloadState(mmsId: Long) {
        writableDatabase.delete("mms_dl", "mms_id=?", arrayOf(mmsId.toString()))
    }

    companion object {
        const val DL_DOWNLOADING = 1
        const val DL_FAILED = 2

        @Volatile private var instance: QuietDb? = null
        fun get(context: Context): QuietDb = instance ?: synchronized(this) {
            instance ?: QuietDb(context.applicationContext).also { instance = it }
        }

    }
}

data class SpamItem(
    val id: Long = 0,
    val kind: String,
    val address: String,
    val body: String,
    val date: Long,
    val subId: Int,
    val reason: String,
    val ruleId: Long?,
    val pduPath: String?,
    val attachments: Int = 0,
    val seen: Boolean = false,
)

internal fun Cursor.str(col: String): String = getColumnIndex(col).let { if (it < 0 || isNull(it)) "" else getString(it) }
internal fun Cursor.long(col: String): Long = getColumnIndex(col).let { if (it < 0 || isNull(it)) 0L else getLong(it) }
internal fun Cursor.int(col: String): Int = getColumnIndex(col).let { if (it < 0 || isNull(it)) 0 else getInt(it) }
internal fun Cursor.strOrNull(col: String): String? = getColumnIndex(col).let { if (it < 0 || isNull(it)) null else getString(it) }
