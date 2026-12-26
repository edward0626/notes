package io.github.edward0626.todaynotes

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** 一筆記事。刪除後會保留成「墓碑」（deleted = true），這樣其他裝置同步時才知道要刪。 */
data class Note(
    val id: String,
    val text: String,
    val done: Boolean,
    val createdAt: Long,
    val updatedAt: Long,
    val deleted: Boolean,
    /** 完成的時間（未完成為 0）。清單清掉後靠它歸檔到當月的完成紀錄。 */
    val doneAt: Long = 0
)

data class NotesData(val date: String, val items: List<Note>)

/**
 * 本機資料檔（filesDir/notes.json）。格式與網頁版完全相同：
 * { "date": "2026-12-26", "updatedAt": 123, "items": [ { id, text, done, createdAt, updatedAt, deleted } ] }
 */
object Store {
    private const val FILE = "notes.json"
    private const val TOMBSTONE_KEEP_MS = 30L * 24 * 60 * 60 * 1000
    private val lock = Any()

    fun today(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    // ── 對外操作 ─────────────────────────

    /** 目前要顯示的項目（已處理跨日清除）。 */
    fun visible(ctx: Context): List<Note> = synchronized(lock) {
        val data = loadRolled(ctx)
        data.items.filter { !it.deleted }
    }

    fun add(ctx: Context, text: String, done: Boolean = false) = synchronized(lock) {
        val t = text.trim()
        if (t.isEmpty()) return@synchronized
        val now = System.currentTimeMillis()
        val id = now.toString() + "-" + java.lang.Long.toString((Math.random() * 60466176).toLong(), 36)
        val data = loadRolled(ctx)
        save(ctx, data.copy(items = sorted(data.items + Note(id, t, done, now, now, false, if (done) now else 0))))
    }

    fun toggle(ctx: Context, id: String) = change(ctx, id) {
        it.copy(done = !it.done, doneAt = if (it.done) 0 else System.currentTimeMillis())
    }

    /** 已完成、且已從清單消失的項目：同步時要寫進各月的完成紀錄。 */
    fun archiveCandidates(ctx: Context): List<Note> = synchronized(lock) {
        load(ctx).items.filter { it.deleted && it.done && it.doneAt > 0 }
    }

    fun delete(ctx: Context, id: String) = change(ctx, id) { it.copy(deleted = true) }

    private fun change(ctx: Context, id: String, f: (Note) -> Note) = synchronized(lock) {
        val now = System.currentTimeMillis()
        val data = loadRolled(ctx)
        save(ctx, data.copy(items = data.items.map {
            if (it.id == id) f(it).copy(updatedAt = now) else it
        }))
    }

    /**
     * 把雲端內容併入本機並存檔。
     * @return Pair(合併後要上傳的 JSON, 雲端是否需要更新)
     */
    fun mergeRemote(ctx: Context, remoteJson: String?): Pair<String, Boolean> = synchronized(lock) {
        val local = loadRolled(ctx)
        // 雲端有檔案卻讀不懂時直接丟例外中止同步，絕不能把它當成「雲端是空的」而覆蓋掉
        val remote = remoteJson?.let { parse(it) }
        if (remote == null) {
            return@synchronized Pair(toJson(local), true)
        }
        val byId = LinkedHashMap<String, Note>()
        for (n in local.items) byId[n.id] = n
        for (r in remote.items) {
            val l = byId[r.id]
            byId[r.id] = if (l == null) r else newer(l, r)
        }
        val merged = rollover(NotesData(local.date, sorted(byId.values)))
        save(ctx, merged)
        val cleaned = prune(merged)
        Pair(toJson(cleaned), cleaned.items != prune(remote).items || remote.date != cleaned.date)
    }

    // ── 內部 ─────────────────────────

    private fun newer(a: Note, b: Note): Note = when {
        a.updatedAt != b.updatedAt -> if (a.updatedAt > b.updatedAt) a else b
        a.deleted != b.deleted -> if (a.deleted) a else b
        a.done != b.done -> if (a.done) a else b
        else -> a
    }

    // 一次性調整，和網頁版 index.html 的 flipLegacy 完全相同（兩邊的常數必須一致）：
    // 改成「新的在上」之前匯入的那批記事是照畫面由上到下建立的，把建立時間對著 FLIP_LOW 鏡射到更早，
    // 維持原本的上下順序。鏡射後落在 FLIP_LOW 之前，重複執行不會再動到。
    private const val FLIP_LOW = 1798214400000L   // 台灣時間 2026-12-26 00:00
    private const val FLIP_HIGH = 1798304998000L  // 改版當下
    private fun flipLegacy(n: Note): Note =
        if (n.createdAt >= FLIP_LOW && n.createdAt < FLIP_HIGH)
            n.copy(createdAt = 2 * FLIP_LOW - n.createdAt, updatedAt = maxOf(n.updatedAt + 1, FLIP_HIGH))
        else n

    private fun sorted(items: Collection<Note>): List<Note> =
        // 新的排最上面
        items.sortedWith(compareByDescending<Note> { it.createdAt }.thenByDescending { it.id })

    /** 今天 00:00 以前就完成的項目清掉（標成墓碑）。沒有變動時回傳原物件。 */
    private fun rollover(data: NotesData): NotesData {
        val cal = Calendar.getInstance()
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        val midnight = cal.timeInMillis
        val t = today()
        val stale = data.items.any { it.done && !it.deleted && it.updatedAt < midnight }
        if (!stale && data.date == t) return data
        val now = System.currentTimeMillis()
        return NotesData(t, data.items.map {
            if (it.done && !it.deleted && it.updatedAt < midnight) it.copy(deleted = true, updatedAt = now) else it
        })
    }

    private fun loadRolled(ctx: Context): NotesData {
        val data = load(ctx)
        val rolled = rollover(data)
        if (rolled !== data) save(ctx, rolled)
        return rolled
    }

    private fun load(ctx: Context): NotesData {
        val f = File(ctx.filesDir, FILE)
        if (!f.exists()) return NotesData(today(), emptyList())
        return runCatching { parse(f.readText()) }.getOrElse { NotesData(today(), emptyList()) }
    }

    private fun save(ctx: Context, data: NotesData) {
        val f = File(ctx.filesDir, FILE)
        val tmp = File(ctx.filesDir, "$FILE.tmp")
        tmp.writeText(toJson(prune(data)))
        if (!tmp.renameTo(f)) {
            f.writeText(tmp.readText())
            tmp.delete()
        }
    }

    /** 丟掉太舊的墓碑，避免檔案無限長大。 */
    private fun prune(data: NotesData): NotesData {
        val limit = System.currentTimeMillis() - TOMBSTONE_KEEP_MS
        return data.copy(items = data.items.filter { !it.deleted || it.updatedAt > limit })
    }

    private fun parse(json: String): NotesData {
        val o = JSONObject(json)
        val topUpdated = o.optLong("updatedAt", 0)
        val arr = o.optJSONArray("items") ?: JSONArray()
        val items = ArrayList<Note>()
        for (i in 0 until arr.length()) {
            val it = arr.optJSONObject(i) ?: continue
            val id = it.optString("id")
            if (id.isEmpty()) continue
            // 舊版網頁資料沒有 createdAt / updatedAt：從 id 開頭的時間戳推回來
            val fromId = id.substringBefore('-').toLongOrNull() ?: 0L
            val done = it.optBoolean("done", false)
            val updatedAt = it.optLong("updatedAt", topUpdated)
            items.add(
                flipLegacy(
                    Note(
                        id = id,
                        text = it.optString("text"),
                        done = done,
                        createdAt = it.optLong("createdAt", fromId),
                        updatedAt = updatedAt,
                        deleted = it.optBoolean("deleted", false),
                        doneAt = if (!done) 0 else it.optLong("doneAt", 0).takeIf { v -> v > 0 } ?: updatedAt
                    )
                )
            )
        }
        return NotesData(o.optString("date", today()), sorted(items))
    }

    private fun toJson(data: NotesData): String {
        val arr = JSONArray()
        var maxUpdated = 0L
        for (n in data.items) {
            if (n.updatedAt > maxUpdated) maxUpdated = n.updatedAt
            val o = JSONObject()
            o.put("id", n.id)
            o.put("text", n.text)
            o.put("done", n.done)
            o.put("createdAt", n.createdAt)
            o.put("updatedAt", n.updatedAt)
            o.put("deleted", n.deleted)
            o.put("doneAt", n.doneAt)
            arr.put(o)
        }
        val o = JSONObject()
        o.put("date", data.date)
        o.put("updatedAt", maxUpdated)
        o.put("items", arr)
        return o.toString()
    }
}
