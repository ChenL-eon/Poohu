package com.poohu.app.data.local

import android.content.Context
import com.poohu.app.data.model.HistoryEntry
import com.poohu.app.data.model.HistoryType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 本机浏览历史：记录打开过的比赛、球员评分和虎扑帖子。
 * 同一目标重复浏览时置顶并刷新时间，最多保留 200 条。
 */
class BrowsingHistoryStore(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val lock = Any()

    private val _entries = MutableStateFlow(load())
    val entries: StateFlow<List<HistoryEntry>> = _entries.asStateFlow()

    fun record(entry: HistoryEntry) {
        synchronized(lock) {
            val current = _entries.value
            val updated = buildList {
                add(entry)
                current.forEach { existing ->
                    if (existing.id != entry.id) add(existing)
                }
            }.take(MAX_ITEMS)
            persist(updated)
            _entries.value = updated
        }
    }

    fun remove(id: String) {
        synchronized(lock) {
            val updated = _entries.value.filterNot { it.id == id }
            persist(updated)
            _entries.value = updated
        }
    }

    fun clear() {
        synchronized(lock) {
            prefs.edit().remove(KEY_ENTRIES).apply()
            _entries.value = emptyList()
        }
    }

    private fun load(): List<HistoryEntry> {
        val raw = prefs.getString(KEY_ENTRIES, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val type = runCatching {
                        HistoryType.valueOf(obj.optString("type"))
                    }.getOrNull() ?: continue
                    val id = obj.optString("id")
                    if (id.isBlank()) continue
                    add(
                        HistoryEntry(
                            id = id,
                            type = type,
                            title = obj.optString("title"),
                            subtitle = obj.optString("subtitle"),
                            target = obj.optString("target"),
                            secondary = obj.optString("secondary"),
                            tertiary = obj.optString("tertiary"),
                            viewedAt = obj.optLong("viewedAt", 0L),
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun persist(entries: List<HistoryEntry>) {
        val array = JSONArray()
        entries.forEach { entry ->
            array.put(
                JSONObject()
                    .put("id", entry.id)
                    .put("type", entry.type.name)
                    .put("title", entry.title)
                    .put("subtitle", entry.subtitle)
                    .put("target", entry.target)
                    .put("secondary", entry.secondary)
                    .put("tertiary", entry.tertiary)
                    .put("viewedAt", entry.viewedAt),
            )
        }
        prefs.edit().putString(KEY_ENTRIES, array.toString()).apply()
    }

    companion object {
        private const val PREFS_NAME = "poohu_browsing_history"
        private const val KEY_ENTRIES = "entries_v1"
        private const val MAX_ITEMS = 200

        fun formatTime(millis: Long): String {
            if (millis <= 0L) return ""
            return SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(Date(millis))
        }
    }
}