package io.skipday.tgui

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class CachedMediaMeta(
    val path: String,
    val mtime: Long,
    val size: Long,
    val width: Int,
    val height: Int,
    val durationMs: Long,
    val thumbFile: String,
)

data class CachedDirListing(
    val path: String,
    val parent: String,
    val dirMtime: Long,
    val entries: List<FileEntry>,
)

/**
 * High-speed SQLite cache in app cacheDir for:
 * 1) Unencrypted media thumbnails & metadata (never stores zcrypt files for privacy)
 * 2) Stale-while-revalidate directory listings keyed by (path, showHidden) + dir_mtime
 */
class MediaCacheDb private constructor(context: Context) : SQLiteOpenHelper(
    context.applicationContext,
    File(context.applicationContext.cacheDir, "tgui_media_cache.db").absolutePath,
    null,
    DB_VERSION,
) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS media_cache (
                path TEXT PRIMARY KEY,
                mtime INTEGER NOT NULL,
                size INTEGER NOT NULL,
                width INTEGER NOT NULL DEFAULT 0,
                height INTEGER NOT NULL DEFAULT 0,
                duration_ms INTEGER NOT NULL DEFAULT 0,
                thumb_file TEXT NOT NULL,
                last_accessed INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_media_accessed ON media_cache(last_accessed)")
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS dir_cache (
                cache_key TEXT PRIMARY KEY,
                path TEXT NOT NULL,
                parent TEXT NOT NULL,
                dir_mtime INTEGER NOT NULL,
                entries_json TEXT NOT NULL,
                updated_at INTEGER NOT NULL
            )
            """.trimIndent(),
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS dir_cache (
                    cache_key TEXT PRIMARY KEY,
                    path TEXT NOT NULL,
                    parent TEXT NOT NULL,
                    dir_mtime INTEGER NOT NULL,
                    entries_json TEXT NOT NULL,
                    updated_at INTEGER NOT NULL
                )
                """.trimIndent(),
            )
        }
    }

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        try {
            db.enableWriteAheadLogging()
        } catch (_: Throwable) {}
    }

    private fun dirKey(path: String, showHidden: Boolean): String =
        "$path|${if (showHidden) 1 else 0}"

    fun getDir(path: String, showHidden: Boolean): CachedDirListing? {
        return try {
            val db = readableDatabase
            db.query(
                "dir_cache",
                arrayOf("path", "parent", "dir_mtime", "entries_json"),
                "cache_key = ?",
                arrayOf(dirKey(path, showHidden)),
                null,
                null,
                null,
                "1",
            ).use { c ->
                if (!c.moveToFirst()) return null
                val p = c.getString(0)
                val parent = c.getString(1)
                val dirMtime = c.getLong(2)
                val arr = JSONArray(c.getString(3))
                val entries = ArrayList<FileEntry>(arr.length())
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    entries.add(
                        FileEntry(
                            name = o.optString("n"),
                            path = o.optString("p"),
                            isDir = o.optBoolean("d"),
                            size = o.optLong("s"),
                            modified = o.optLong("m"),
                            readable = o.optBoolean("r", true),
                            writable = o.optBoolean("w", true),
                            ext = o.optString("e"),
                            isZcrypt = o.optBoolean("z", false),
                        ),
                    )
                }
                CachedDirListing(p, parent, dirMtime, entries)
            }
        } catch (_: Throwable) {
            null
        }
    }

    fun putDir(
        path: String,
        showHidden: Boolean,
        parent: String,
        dirMtime: Long,
        entries: List<FileEntry>,
    ) {
        try {
            val arr = JSONArray()
            entries.forEach { e ->
                arr.put(
                    JSONObject()
                        .put("n", e.name)
                        .put("p", e.path)
                        .put("d", e.isDir)
                        .put("s", e.size)
                        .put("m", e.modified)
                        .put("r", e.readable)
                        .put("w", e.writable)
                        .put("e", e.ext)
                        .put("z", e.isZcrypt),
                )
            }
            val cv = ContentValues().apply {
                put("cache_key", dirKey(path, showHidden))
                put("path", path)
                put("parent", parent)
                put("dir_mtime", dirMtime)
                put("entries_json", arr.toString())
                put("updated_at", System.currentTimeMillis())
            }
            writableDatabase.insertWithOnConflict("dir_cache", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
        } catch (_: Throwable) {}
    }

    fun invalidateDir(path: String) {
        try {
            writableDatabase.delete("dir_cache", "path = ?", arrayOf(path))
        } catch (_: Throwable) {}
    }

    fun get(path: String, mtime: Long, size: Long): CachedMediaMeta? {
        return try {
            val db = readableDatabase
            db.query(
                "media_cache",
                arrayOf("path", "mtime", "size", "width", "height", "duration_ms", "thumb_file"),
                "path = ? AND mtime = ? AND size = ?",
                arrayOf(path, mtime.toString(), size.toString()),
                null,
                null,
                null,
                "1",
            ).use { c ->
                if (!c.moveToFirst()) return null
                val meta = CachedMediaMeta(
                    path = c.getString(0),
                    mtime = c.getLong(1),
                    size = c.getLong(2),
                    width = c.getInt(3),
                    height = c.getInt(4),
                    durationMs = c.getLong(5),
                    thumbFile = c.getString(6),
                )
                if (meta.thumbFile.isNotEmpty() && File(meta.thumbFile).let { it.exists() && it.length() > 0 }) {
                    meta
                } else {
                    null
                }
            }
        } catch (_: Throwable) {
            null
        }
    }

    fun put(
        entry: FileEntry,
        width: Int,
        height: Int,
        durationMs: Long,
        thumbFile: String,
    ) {
        // Privacy guard: never cache encrypted zcrypt files
        if (entry.isZcrypt || entry.isDir) return
        try {
            val db = writableDatabase
            val cv = ContentValues().apply {
                put("path", entry.path)
                put("mtime", entry.modified)
                put("size", entry.size)
                put("width", width)
                put("height", height)
                put("duration_ms", durationMs)
                put("thumb_file", thumbFile)
                put("last_accessed", System.currentTimeMillis())
            }
            db.insertWithOnConflict("media_cache", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
            maybePrune(db)
        } catch (_: Throwable) {}
    }

    fun cacheSizeBytes(context: Context): Long {
        var total = 0L
        val cacheDir = context.applicationContext.cacheDir
        val thumbsDir = File(cacheDir, "thumbs")
        thumbsDir.listFiles()?.forEach { total += it.length() }
        listOf("tgui_media_cache.db", "tgui_media_cache.db-wal", "tgui_media_cache.db-shm").forEach { name ->
            val f = File(cacheDir, name)
            if (f.exists()) total += f.length()
        }
        return total
    }

    fun clearAll(context: Context): Long {
        val before = cacheSizeBytes(context)
        try {
            writableDatabase.delete("media_cache", null, null)
            writableDatabase.delete("dir_cache", null, null)
        } catch (_: Throwable) {}
        try {
            val thumbsDir = File(context.applicationContext.cacheDir, "thumbs")
            thumbsDir.listFiles()?.forEach { try { it.delete() } catch (_: Throwable) {} }
        } catch (_: Throwable) {}
        return before
    }

    private var writesSincePrune = 0

    private fun maybePrune(db: SQLiteDatabase) {
        writesSincePrune++
        if (writesSincePrune < 40) return
        writesSincePrune = 0
        try {
            db.rawQuery("SELECT COUNT(*) FROM media_cache", null).use { c ->
                if (c.moveToFirst() && c.getInt(0) > MAX_ENTRIES) {
                    val toDelete = c.getInt(0) - (MAX_ENTRIES - 400)
                    val paths = ArrayList<String>(toDelete)
                    val files = ArrayList<String>(toDelete)
                    db.rawQuery(
                        "SELECT path, thumb_file FROM media_cache ORDER BY last_accessed ASC LIMIT ?",
                        arrayOf(toDelete.toString()),
                    ).use { old ->
                        while (old.moveToNext()) {
                            paths.add(old.getString(0))
                            files.add(old.getString(1))
                        }
                    }
                    db.beginTransaction()
                    try {
                        paths.forEach { p -> db.delete("media_cache", "path = ?", arrayOf(p)) }
                        db.setTransactionSuccessful()
                    } finally {
                        db.endTransaction()
                    }
                    files.forEach { f -> try { File(f).delete() } catch (_: Throwable) {} }
                }
            }
        } catch (_: Throwable) {}
    }

    companion object {
        private const val DB_VERSION = 2
        private const val MAX_ENTRIES = 3000

        @Volatile
        private var instance: MediaCacheDb? = null

        fun getInstance(context: Context): MediaCacheDb {
            return instance ?: synchronized(this) {
                instance ?: MediaCacheDb(context).also { instance = it }
            }
        }
    }
}
