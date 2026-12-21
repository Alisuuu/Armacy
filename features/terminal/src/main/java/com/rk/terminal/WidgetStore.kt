package com.rk.terminal

import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.rk.file.sandboxHomeDir
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

data class StoreWidgetEntry(
    val id: String,
    val name: String,
    val author: String,
    val version: String,
    val description: String,
    val path: String,
    val preview: String,
    val category: String,
    val sizeLabel: String,
    val owlVersion: Int,
) {
    val slug: String
        get() = id.replace("/", "_").replace(Regex("[^a-zA-Z0-9_-]"), "_").lowercase(Locale.ROOT)

    val rawUrl: String
        get() = "https://raw.githubusercontent.com/SimonSchubert/omarchy-widgets/main/$path"

    val previewUrl: String?
        get() = preview.takeIf { it.isNotBlank() }?.let { "https://raw.githubusercontent.com/SimonSchubert/omarchy-widgets/main/$it" }
}

object WidgetStore {
    private const val INDEX_URL = "https://simonschubert.github.io/omarchy-widgets/index.json"
    private const val APPS_INDEX_URL = "https://simonschubert.github.io/omarchy-widgets/apps.json"

    @Volatile
    private var cachedEntries: List<StoreWidgetEntry>? = null

    @Volatile
    private var cachedAppEntries: List<StoreWidgetEntry>? = null

    private val previewCache = java.util.concurrent.ConcurrentHashMap<String, ImageBitmap>()

    private fun cacheFile(): File = File(sandboxHomeDir(), ".cache/omarchy-widgets-index.json")
    private fun appsCacheFile(): File = File(sandboxHomeDir(), ".cache/omarchy-apps-index.json")

    fun installedFileFor(entry: StoreWidgetEntry): File =
        File(sandboxHomeDir(), ".config/omarchy-widgets/${entry.slug}.owl")

    fun installedAppFileFor(entry: StoreWidgetEntry): File =
        File(sandboxHomeDir(), ".config/omarchy-apps/${entry.slug}.owl")

    fun isInstalled(entry: StoreWidgetEntry): Boolean = installedFileFor(entry).isFile
    fun isAppInstalled(entry: StoreWidgetEntry): Boolean = installedAppFileFor(entry).isFile

    suspend fun loadPreviewBitmap(entry: StoreWidgetEntry): ImageBitmap? =
        withContext(Dispatchers.IO) {
            val urlStr = entry.previewUrl ?: return@withContext null
            previewCache[entry.id]?.let { return@withContext it }
            runCatching {
                val diskFile = File(sandboxHomeDir(), ".cache/omarchy-previews/${entry.slug}.png")
                val bytes =
                    if (diskFile.isFile && diskFile.length() > 0L) {
                        diskFile.readBytes()
                    } else {
                        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                            connectTimeout = 8_000
                            readTimeout = 10_000
                            requestMethod = "GET"
                            setRequestProperty("User-Agent", "Armacy-OWL/1.0")
                        }
                        try {
                            if (conn.responseCode !in 200..299) return@withContext null
                            val data = conn.inputStream.readBytes()
                            runCatching {
                                diskFile.parentFile?.mkdirs()
                                diskFile.writeBytes(data)
                            }
                            data
                        } finally {
                            conn.disconnect()
                        }
                    }
                val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                if (bmp != null) previewCache[entry.id] = bmp
                bmp
            }.getOrNull()
        }

    suspend fun fetchCatalog(forceRefresh: Boolean = false): Result<List<StoreWidgetEntry>> =
        withContext(Dispatchers.IO) {
            if (!forceRefresh) {
                cachedEntries?.let { if (it.isNotEmpty()) return@withContext Result.success(it) }
            }
            runCatching {
                val jsonText =
                    runCatching { httpGet(INDEX_URL) }.getOrElse { netErr ->
                        val cf = cacheFile()
                        if (cf.isFile) cf.readText() else throw netErr
                    }
                runCatching {
                    cacheFile().parentFile?.mkdirs()
                    cacheFile().writeText(jsonText)
                }
                val parsed = parseIndex(jsonText)
                cachedEntries = parsed
                parsed
            }
        }

    suspend fun installWidget(entry: StoreWidgetEntry): Result<File> =
        withContext(Dispatchers.IO) {
            runCatching {
                val owlSource = httpGet(entry.rawUrl)
                val dest = installedFileFor(entry)
                dest.parentFile?.mkdirs()
                dest.writeText(owlSource)
                dest
            }
        }

    fun removeWidget(entry: StoreWidgetEntry): Boolean {
        val f = installedFileFor(entry)
        return if (f.isFile) f.delete() else false
    }

    suspend fun fetchAppsCatalog(forceRefresh: Boolean = false): Result<List<StoreWidgetEntry>> =
        withContext(Dispatchers.IO) {
            if (!forceRefresh) {
                cachedAppEntries?.let { if (it.isNotEmpty()) return@withContext Result.success(it) }
            }
            runCatching {
                val jsonText =
                    runCatching { httpGet(APPS_INDEX_URL) }.getOrElse { netErr ->
                        val cf = appsCacheFile()
                        if (cf.isFile) cf.readText() else throw netErr
                    }
                runCatching {
                    appsCacheFile().parentFile?.mkdirs()
                    appsCacheFile().writeText(jsonText)
                }
                val parsed = parseIndex(jsonText, arrayKey = "apps")
                cachedAppEntries = parsed
                parsed
            }
        }

    suspend fun installApp(entry: StoreWidgetEntry): Result<File> =
        withContext(Dispatchers.IO) {
            runCatching {
                val owlSource = httpGet(entry.rawUrl)
                val dest = installedAppFileFor(entry)
                dest.parentFile?.mkdirs()
                dest.writeText(owlSource)
                dest
            }
        }

    fun removeApp(entry: StoreWidgetEntry): Boolean {
        val f = installedAppFileFor(entry)
        return if (f.isFile) f.delete() else false
    }

    private fun parseIndex(jsonText: String, arrayKey: String = "widgets"): List<StoreWidgetEntry> {
        val root = JSONObject(jsonText)
        val arr = root.optJSONArray(arrayKey) ?: return emptyList()
        val list = ArrayList<StoreWidgetEntry>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val id = obj.optString("id").trim()
            val name = obj.optString("name").trim()
            val path = obj.optString("path").trim()
            if (id.isEmpty() || name.isEmpty() || path.isEmpty()) continue
            val sizeArr = obj.optJSONArray("size")
            val sizeLabel =
                if (sizeArr != null && sizeArr.length() >= 2) {
                    "${sizeArr.optInt(0, 3)}x${sizeArr.optInt(1, 1)}"
                } else "3x1"
            list.add(
                StoreWidgetEntry(
                    id = id,
                    name = name,
                    author = obj.optString("author", "").trim(),
                    version = obj.optString("version", "1.0").trim(),
                    description = obj.optString("description", "").trim(),
                    path = path,
                    preview = obj.optString("preview", "").trim(),
                    category = obj.optString("category", "misc").trim(),
                    sizeLabel = sizeLabel,
                    owlVersion = obj.optInt("owl", 1),
                )
            )
        }
        return list
    }

    private fun httpGet(urlStr: String): String {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 15_000
            requestMethod = "GET"
            setRequestProperty("User-Agent", "Armacy-OWL/1.0")
        }
        return conn.useInputStreamText()
    }

    private fun HttpURLConnection.useInputStreamText(): String {
        try {
            val code = responseCode
            if (code !in 200..299) {
                throw IllegalStateException("HTTP $code")
            }
            return inputStream.bufferedReader().use { it.readText() }
        } finally {
            disconnect()
        }
    }
}
