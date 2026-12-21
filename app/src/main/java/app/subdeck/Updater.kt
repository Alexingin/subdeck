package app.subdeck

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

data class UpdateInfo(val build: Int, val title: String, val apkUrl: String, val sizeBytes: Long, val notes: String)

/** Обновления из GitHub Releases (релиз "latest", который публикует CI). */
object Updater {
    val currentBuild: Int get() = BuildConfig.VERSION_CODE
    val currentVersion: String get() = BuildConfig.VERSION_NAME

    private val assetName get() = if (BuildConfig.DEBUG) "SubDeck-debug.apk" else "SubDeck.apk"

    private fun open(url: String): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "SubDeck-Android")
        }

    /** null — обновлений нет. Бросает исключение при ошибке сети/доступа. */
    suspend fun check(): UpdateInfo? = withContext(Dispatchers.IO) {
        val c = open("https://api.github.com/repos/${BuildConfig.UPDATE_REPO}/releases/tags/latest")
        c.setRequestProperty("Accept", "application/vnd.github+json")
        val code = c.responseCode
        if (code == 404) error("Релиз не найден: возможно, прямо сейчас публикуется новая сборка. Попробуйте через пару минут.")
        if (code != 200) error("GitHub ответил $code")
        val json = JSONObject(c.inputStream.bufferedReader().use { it.readText() })
        val title = json.optString("name")
        val build = Regex("""(\d+)\s*$""").find(title)?.groupValues?.get(1)?.toIntOrNull()
            ?: error("Не удалось понять номер сборки: $title")
        val assets = json.getJSONArray("assets")
        var url: String? = null
        var size = 0L
        for (i in 0 until assets.length()) {
            val a = assets.getJSONObject(i)
            if (a.optString("name") == assetName) { url = a.optString("browser_download_url"); size = a.optLong("size") }
        }
        if (url == null) error("В релизе нет $assetName")
        if (build <= currentBuild) null else UpdateInfo(build, title, url, size, json.optString("body"))
    }

    suspend fun download(context: Context, info: UpdateInfo, onProgress: (Float) -> Unit): File = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val file = File(dir, "SubDeck-${info.build}.apk")
        val c = open(info.apkUrl)
        if (c.responseCode != 200) error("Скачивание: код ${c.responseCode}")
        val total = c.contentLengthLong.takeIf { it > 0 } ?: info.sizeBytes
        c.inputStream.use { input ->
            file.outputStream().use { out ->
                val buf = ByteArray(64 * 1024)
                var done = 0L
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    done += n
                    if (total > 0) onProgress(done.toFloat() / total)
                }
            }
        }
        file
    }

    fun canInstall(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls()

    fun openInstallPermissionSettings(context: Context) {
        context.startActivity(
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    fun install(context: Context, file: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        context.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}
