package com.abhishek.floatsuite

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class NoteItem(
    val id: String,
    var folder: String,
    var content: String,
    var isDeleted: Boolean = false,
    var timestamp: Long = System.currentTimeMillis()
)

object AppPrefs {
    private const val PREF_NAME = "floatsuite_prefs"
    private const val SEVEN_DAYS_MS = 7L * 24L * 60L * 60L * 1000L

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    // Module toggles
    fun isFloatOn(ctx: Context) = prefs(ctx).getBoolean("float_on", false)
    fun setFloatOn(ctx: Context, v: Boolean) = prefs(ctx).edit().putBoolean("float_on", v).apply()

    fun isGoogleOn(ctx: Context) = prefs(ctx).getBoolean("google_on", true)
    fun setGoogleOn(ctx: Context, v: Boolean) = prefs(ctx).edit().putBoolean("google_on", v).apply()

    fun isNotesOn(ctx: Context) = prefs(ctx).getBoolean("notes_on", true)
    fun setNotesOn(ctx: Context, v: Boolean) = prefs(ctx).edit().putBoolean("notes_on", v).apply()

    fun isLensOn(ctx: Context) = prefs(ctx).getBoolean("lens_on", true)
    fun setLensOn(ctx: Context, v: Boolean) = prefs(ctx).edit().putBoolean("lens_on", v).apply()

    fun isCalcOn(ctx: Context) = prefs(ctx).getBoolean("calc_on", false)
    fun setCalcOn(ctx: Context, v: Boolean) = prefs(ctx).edit().putBoolean("calc_on", v).apply()

    // Window Size Preset: 0 = Full, 1 = Half, 2 = Compact
    fun getWindowSize(ctx: Context) = prefs(ctx).getInt("win_size", 1)
    fun setWindowSize(ctx: Context, v: Int) = prefs(ctx).edit().putInt("win_size", v).apply()

    // Annotation settings
    fun getPenWidth(ctx: Context) = prefs(ctx).getFloat("pen_width", 8f)
    fun setPenWidth(ctx: Context, v: Float) = prefs(ctx).edit().putFloat("pen_width", v).apply()

    fun getPenWetness(ctx: Context) = prefs(ctx).getInt("pen_wetness", 255)
    fun setPenWetness(ctx: Context, v: Int) = prefs(ctx).edit().putInt("pen_wetness", v).apply()

    fun getEraserSize(ctx: Context) = prefs(ctx).getFloat("eraser_size", 36f)
    fun setEraserSize(ctx: Context, v: Float) = prefs(ctx).edit().putFloat("eraser_size", v).apply()

    fun getSheetOpacity(ctx: Context) = prefs(ctx).getInt("sheet_opacity", 15)
    fun setSheetOpacity(ctx: Context, v: Int) = prefs(ctx).edit().putInt("sheet_opacity", v).apply()

    fun isAutoHideOnLock(ctx: Context) = prefs(ctx).getBoolean("auto_hide_lock", false)
    fun setAutoHideOnLock(ctx: Context, v: Boolean) = prefs(ctx).edit().putBoolean("auto_hide_lock", v).apply()

    // Notes settings
    fun getNotesFontSize(ctx: Context) = prefs(ctx).getFloat("notes_font_size", 15f)
    fun setNotesFontSize(ctx: Context, v: Float) = prefs(ctx).edit().putFloat("notes_font_size", v).apply()

    fun getNotesBgColor(ctx: Context) = prefs(ctx).getInt("notes_bg_color", 0xFF1E293B.toInt())
    fun setNotesBgColor(ctx: Context, v: Int) = prefs(ctx).edit().putInt("notes_bg_color", v).apply()

    // Notes Storage (Internal JSON + Automatic 7-Day Purge)
    private fun notesFile(ctx: Context) = File(ctx.filesDir, "notes_db.json")

    fun loadNotes(ctx: Context): MutableList<NoteItem> {
        val list = mutableListOf<NoteItem>()
        val f = notesFile(ctx)
        if (!f.exists()) return list
        val now = System.currentTimeMillis()
        var purged = false
        return try {
            val arr = JSONArray(f.readText())
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val ts = o.optLong("ts", now)
                if (now - ts > SEVEN_DAYS_MS) {
                    purged = true
                    continue
                }
                list.add(
                    NoteItem(
                        o.getString("id"),
                        o.optString("folder", "General"),
                        o.optString("content", ""),
                        o.optBoolean("deleted", false),
                        ts
                    )
                )
            }
            if (purged) saveNotes(ctx, list)
            list
        } catch (_: Exception) {
            list
        }
    }

    fun saveNotes(ctx: Context, notes: List<NoteItem>) {
        val arr = JSONArray()
        for (n in notes) {
            val o = JSONObject()
            o.put("id", n.id)
            o.put("folder", n.folder)
            o.put("content", n.content)
            o.put("deleted", n.isDeleted)
            o.put("ts", n.timestamp)
            arr.put(o)
        }
        notesFile(ctx).writeText(arr.toString())
    }

    // Live history upsert: never erases saved history when user clears text
    fun upsertNoteHistory(ctx: Context, id: String, folder: String, content: String) {
        val trimmed = content.trim()
        if (trimmed.isEmpty()) return
        val list = loadNotes(ctx)
        val existing = list.find { it.id == id }
        val now = System.currentTimeMillis()
        if (existing != null) {
            existing.content = trimmed
            existing.timestamp = now
        } else {
            list.add(0, NoteItem(id, folder, trimmed, false, now))
        }
        saveNotes(ctx, list)
    }

    // Calculator Pages Storage
    private fun calcFile(ctx: Context) = File(ctx.filesDir, "calc_pages.json")

    fun loadCalcPages(ctx: Context): MutableList<String> {
        val f = calcFile(ctx)
        if (!f.exists()) return mutableListOf("")
        return try {
            val arr = JSONArray(f.readText())
            val out = mutableListOf<String>()
            for (i in 0 until arr.length()) out.add(arr.getString(i))
            if (out.isEmpty()) out.add("")
            out
        } catch (_: Exception) {
            mutableListOf("")
        }
    }

    fun saveCalcPages(ctx: Context, pages: List<String>) {
        val arr = JSONArray()
        pages.forEach { arr.put(it) }
        calcFile(ctx).writeText(arr.toString())
    }
}
