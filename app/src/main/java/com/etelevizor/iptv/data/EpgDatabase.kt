package com.etelevizor.iptv.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.etelevizor.iptv.model.EpgNowNext
import com.etelevizor.iptv.model.EpgProgram

class EpgDatabase(context: Context) : SQLiteOpenHelper(context, "epg_cache.db", null, 1) {

    init {
        // WAL mode allows concurrent reads while EPG updates in background without DB lock freezes!
        try {
            setWriteAheadLoggingEnabled(true)
        } catch (_: Exception) {
        }
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS epg_programs (
                channel_key TEXT NOT NULL,
                title TEXT NOT NULL,
                description TEXT,
                category TEXT,
                start_ms INTEGER NOT NULL,
                end_ms INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS idx_epg_channel_time ON epg_programs(channel_key, start_ms, end_ms)"
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS epg_channel_alias (
                alias_key TEXT PRIMARY KEY,
                channel_key TEXT NOT NULL
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS epg_programs")
        db.execSQL("DROP TABLE IF EXISTS epg_channel_alias")
        onCreate(db)
    }

    fun insertAliases(aliases: Map<String, String>) {
        if (aliases.isEmpty()) return
        val db = writableDatabase
        db.beginTransaction()
        try {
            val stmt = db.compileStatement(
                "INSERT OR REPLACE INTO epg_channel_alias(alias_key, channel_key) VALUES(?, ?)"
            )
            for ((alias, chKey) in aliases) {
                stmt.bindString(1, alias)
                stmt.bindString(2, chKey)
                stmt.executeInsert()
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun insertProgramsBatch(programs: List<EpgProgram>) {
        if (programs.isEmpty()) return
        val db = writableDatabase
        db.beginTransaction()
        try {
            val stmt = db.compileStatement(
                "INSERT INTO epg_programs(channel_key, title, description, category, start_ms, end_ms) VALUES(?, ?, ?, ?, ?, ?)"
            )
            for (p in programs) {
                stmt.bindString(1, p.channelKey)
                stmt.bindString(2, p.title)
                stmt.bindString(3, p.description)
                stmt.bindString(4, p.category)
                stmt.bindLong(5, p.startTimeMs)
                stmt.bindLong(6, p.endTimeMs)
                stmt.executeInsert()
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun resolveChannelKeys(candidateKeys: List<String>): List<String> {
        if (candidateKeys.isEmpty()) return emptyList()
        val resolved = LinkedHashSet<String>()
        resolved.addAll(candidateKeys)
        val db = readableDatabase
        for (key in candidateKeys) {
            db.rawQuery(
                "SELECT channel_key FROM epg_channel_alias WHERE alias_key = ? LIMIT 1",
                arrayOf(key)
            ).use { c ->
                if (c.moveToFirst()) resolved.add(c.getString(0))
            }
        }
        return resolved.toList()
    }

    fun getNowNext(candidateKeys: List<String>, nowMs: Long = System.currentTimeMillis()): EpgNowNext {
        val keys = resolveChannelKeys(candidateKeys)
        if (keys.isEmpty()) return EpgNowNext()
        val db = readableDatabase
        val placeholders = keys.joinToString(",") { "?" }

        var current: EpgProgram? = null
        val argsNow = (keys + nowMs.toString() + nowMs.toString()).toTypedArray()
        db.rawQuery(
            """
            SELECT channel_key, title, description, category, start_ms, end_ms
            FROM epg_programs
            WHERE channel_key IN ($placeholders) AND start_ms <= ? AND end_ms > ?
            ORDER BY start_ms DESC LIMIT 1
            """.trimIndent(),
            argsNow
        ).use { c ->
            if (c.moveToFirst()) {
                current = EpgProgram(
                    channelKey = c.getString(0),
                    title = c.getString(1),
                    description = c.getString(2).orEmpty(),
                    category = c.getString(3).orEmpty(),
                    startTimeMs = c.getLong(4),
                    endTimeMs = c.getLong(5)
                )
            }
        }

        var next: EpgProgram? = null
        val nextAfter = current?.endTimeMs ?: nowMs
        val argsNext = (keys + nextAfter.toString()).toTypedArray()
        db.rawQuery(
            """
            SELECT channel_key, title, description, category, start_ms, end_ms
            FROM epg_programs
            WHERE channel_key IN ($placeholders) AND start_ms >= ?
            ORDER BY start_ms ASC LIMIT 1
            """.trimIndent(),
            argsNext
        ).use { c ->
            if (c.moveToFirst()) {
                next = EpgProgram(
                    channelKey = c.getString(0),
                    title = c.getString(1),
                    description = c.getString(2).orEmpty(),
                    category = c.getString(3).orEmpty(),
                    startTimeMs = c.getLong(4),
                    endTimeMs = c.getLong(5)
                )
            }
        }

        return EpgNowNext(current, next)
    }

    fun getSchedule(
        candidateKeys: List<String>,
        fromMs: Long,
        toMs: Long
    ): List<EpgProgram> {
        val keys = resolveChannelKeys(candidateKeys)
        if (keys.isEmpty()) return emptyList()
        val db = readableDatabase
        val placeholders = keys.joinToString(",") { "?" }
        val args = (keys + toMs.toString() + fromMs.toString()).toTypedArray()
        val result = mutableListOf<EpgProgram>()
        db.rawQuery(
            """
            SELECT channel_key, title, description, category, start_ms, end_ms
            FROM epg_programs
            WHERE channel_key IN ($placeholders) AND start_ms < ? AND end_ms > ?
            ORDER BY start_ms ASC
            """.trimIndent(),
            args
        ).use { c ->
            while (c.moveToNext()) {
                result.add(
                    EpgProgram(
                        channelKey = c.getString(0),
                        title = c.getString(1),
                        description = c.getString(2).orEmpty(),
                        category = c.getString(3).orEmpty(),
                        startTimeMs = c.getLong(4),
                        endTimeMs = c.getLong(5)
                    )
                )
            }
        }
        return result
    }

    fun searchPrograms(
        query: String,
        fromMs: Long,
        toMs: Long,
        limit: Int = 120
    ): List<EpgProgram> {
        val q = query.trim()
        if (q.length < 2) return emptyList()
        val like = "%$q%"
        val result = mutableListOf<EpgProgram>()
        val db = readableDatabase
        db.rawQuery(
            """
            SELECT channel_key, title, description, category, start_ms, end_ms
            FROM epg_programs
            WHERE end_ms > ? AND start_ms < ?
              AND (LOWER(title) LIKE LOWER(?) OR LOWER(description) LIKE LOWER(?))
            ORDER BY start_ms ASC
            LIMIT ?
            """.trimIndent(),
            arrayOf(fromMs.toString(), toMs.toString(), like, like, limit.toString())
        ).use { c ->
            while (c.moveToNext()) {
                result.add(
                    EpgProgram(
                        channelKey = c.getString(0),
                        title = c.getString(1),
                        description = c.getString(2).orEmpty(),
                        category = c.getString(3).orEmpty(),
                        startTimeMs = c.getLong(4),
                        endTimeMs = c.getLong(5)
                    )
                )
            }
        }
        return result
    }

    fun getAliasesReverseMap(): Map<String, Set<String>> {
        val map = HashMap<String, MutableSet<String>>()
        readableDatabase.rawQuery("SELECT alias_key, channel_key FROM epg_channel_alias", null).use { c ->
            while (c.moveToNext()) {
                val alias = c.getString(0)
                val chKey = c.getString(1)
                map.getOrPut(chKey) { HashSet() }.add(alias)
            }
        }
        return map
    }

    /**
     * Loads a lightweight in-memory map of currently airing & next programs for ALL channels
     * in one fast indexed background query (eliminates main-thread SQLite queries during scroll!).
     */
    fun loadLiveWindowSnapshot(nowMs: Long): Pair<Map<String, EpgNowNext>, Map<String, String>> {
        val byChannelKey = HashMap<String, EpgNowNext>()
        val aliasToKey = HashMap<String, String>()
        try {
            val db = readableDatabase
            db.rawQuery("SELECT alias_key, channel_key FROM epg_channel_alias", null).use { c ->
                while (c.moveToNext()) {
                    aliasToKey[c.getString(0)] = c.getString(1)
                }
            }
            val windowEnd = nowMs + 6L * 3600_000L
            val curMap = HashMap<String, EpgProgram>()
            val nextMap = HashMap<String, EpgProgram>()
            db.rawQuery(
                """
                SELECT channel_key, title, description, category, start_ms, end_ms
                FROM epg_programs
                WHERE end_ms > ? AND start_ms < ?
                ORDER BY start_ms ASC
                """.trimIndent(),
                arrayOf(nowMs.toString(), windowEnd.toString())
            ).use { c ->
                while (c.moveToNext()) {
                    val key = c.getString(0)
                    val start = c.getLong(4)
                    val end = c.getLong(5)
                    val prog = EpgProgram(
                        channelKey = key,
                        title = c.getString(1),
                        description = c.getString(2).orEmpty(),
                        category = c.getString(3).orEmpty(),
                        startTimeMs = start,
                        endTimeMs = end
                    )
                    if (nowMs in start until end) {
                        curMap[key] = prog
                    } else if (start >= nowMs && !nextMap.containsKey(key)) {
                        nextMap[key] = prog
                    }
                }
            }
            val allKeys = HashSet<String>()
            allKeys.addAll(curMap.keys)
            allKeys.addAll(nextMap.keys)
            for (k in allKeys) {
                byChannelKey[k] = EpgNowNext(curMap[k], nextMap[k])
            }
        } catch (_: Exception) {
            // Safe fallback if DB is busy
        }
        return byChannelKey to aliasToKey
    }

    fun pruneOldPrograms(olderThanMs: Long) {
        writableDatabase.delete("epg_programs", "end_ms < ?", arrayOf(olderThanMs.toString()))
    }

    fun clearAll() {
        val db = writableDatabase
        db.delete("epg_programs", null, null)
        db.delete("epg_channel_alias", null, null)
    }

    fun getProgramCount(): Long {
        readableDatabase.rawQuery("SELECT COUNT(*) FROM epg_programs", null).use { c ->
            return if (c.moveToFirst()) c.getLong(0) else 0L
        }
    }
}
