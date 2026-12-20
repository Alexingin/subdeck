package app.subdeck

import android.content.Context

data class RecentFile(val uri: String, val name: String)

class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("subdeck", Context.MODE_PRIVATE)

    fun recent(): List<RecentFile> =
        sp.getString("recent", "")!!.split('\n').filter { it.isNotBlank() }.mapNotNull {
            val parts = it.split('\t')
            if (parts.size == 2) RecentFile(parts[0], parts[1]) else null
        }

    fun addRecent(uri: String, name: String) {
        val list = listOf(RecentFile(uri, name)) + recent().filter { it.uri != uri }
        sp.edit().putString("recent", list.take(15).joinToString("\n") { "${it.uri}\t${it.name}" }).apply()
    }

    fun removeRecent(uri: String) {
        sp.edit().putString("recent", recent().filter { it.uri != uri }.joinToString("\n") { "${it.uri}\t${it.name}" }).apply()
    }

    fun videoFor(subUri: String): String? = sp.getString("video:$subUri", null)
    fun setVideoFor(subUri: String, videoUri: String?) {
        sp.edit().apply { if (videoUri == null) remove("video:$subUri") else putString("video:$subUri", videoUri) }.apply()
    }

    var autosaveName: String?
        get() = sp.getString("autosave_name", null)
        set(v) = sp.edit().putString("autosave_name", v).apply()

    var autosaveUri: String?
        get() = sp.getString("autosave_uri", null)
        set(v) = sp.edit().putString("autosave_uri", v).apply()

    var seekOnSelect: Boolean
        get() = sp.getBoolean("seek_on_select", true)
        set(v) = sp.edit().putBoolean("seek_on_select", v).apply()

    var qaAutoPlay: Boolean
        get() = sp.getBoolean("qa_autoplay", false)
        set(v) = sp.edit().putBoolean("qa_autoplay", v).apply()

    var autoPlayOnSelect: Boolean
        get() = sp.getBoolean("autoplay_on_select", false)
        set(v) = sp.edit().putBoolean("autoplay_on_select", v).apply()

    var timingExpanded: Boolean
        get() = sp.getBoolean("timing_expanded", true)
        set(v) = sp.edit().putBoolean("timing_expanded", v).apply()

    var gridTwoLines: Boolean
        get() = sp.getBoolean("grid_two_lines", false)
        set(v) = sp.edit().putBoolean("grid_two_lines", v).apply()
}
