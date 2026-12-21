package com.rk.theme

import android.app.Application
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.graphics.Color
import androidx.core.content.pm.PackageInfoCompat
import androidx.core.graphics.toColorInt
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.rk.activities.settings.SettingsActivity
import com.rk.common.XedPackage
import com.rk.extension.manager.StoreManager
import com.rk.extension.model.PackageCache
import com.rk.file.FileOperations
import com.rk.file.FileWrapper
import com.rk.file.childSafe
import com.rk.file.sandboxHomeDir
import com.rk.file.themeDir
import com.rk.resources.getFilledString
import com.rk.resources.getString
import com.rk.resources.strings
import com.rk.utils.application
import com.rk.utils.dialogRes
import com.rk.utils.errorDialog
import com.rk.utils.logError
import com.rk.utils.okHttpClient
import com.rk.utils.toast
import java.io.File
import java.io.FileOutputStream
import java.util.Properties
import java.util.zip.ZipInputStream
import okhttp3.Request
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.MissingFieldException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement as KJsonElement

@Serializable
data class ThemeEntry(
    val id: String,
    val manifest: ThemeManifest,
    val size: Long? = null,
    val createdAt: Long,
    val updatedAt: Long,
)

data class OmarchyStoreItem(
    val id: String,
    val name: String,
    val owner: String,
    val repoUrl: String,
    val description: String,
    val stars: Int = 0,
    val defaultBranch: String = "main",
)

data class OmarchyThemePreview(
    val background: String? = null,
    val foreground: String? = null,
    val accent: String? = null,
    val palette: List<String> = emptyList(),
    val previewImageUrl: String? = null,
)

class ThemeManager(private val context: Application) : CoroutineScope by CoroutineScope(Dispatchers.IO) {
    private val mutex = Mutex()
    private val json = Json {
        ignoreUnknownKeys = true
        allowTrailingComma = true
    }

    val loadedThemes = mutableStateListOf<ThemeHolder>().apply { addAll(builtInThemes) }
    val localThemes = mutableStateMapOf<String, LocalTheme>()
    val storeThemes = mutableStateMapOf<String, StoreTheme>()

    fun isInstalled(id: String) = localThemes.containsKey(id)

    fun getTheme(id: String): ThemePackage? {
        val local = localThemes[id]
        val store = storeThemes[id]

        return when {
            (local != null && store != null) -> UpdatableTheme(local, store)
            local != null -> local
            store != null -> store
            else -> null
        }
    }

    fun getSyncedThemes(): List<ThemePackage> {
        val allIds = localThemes.keys + storeThemes.keys
        return allIds.mapNotNull { getTheme(it) }
    }

    fun uninstallTheme(theme: ThemeHolder) {
        val localTheme = localThemes[theme.id] ?: return
        File(localTheme.installPath).deleteRecursively()

        loadedThemes.remove(theme)
    }

    private suspend fun calcSize(dir: File): Long {
        return FileOperations.calculateContent(FileWrapper(dir)).totalSize
    }

    private fun resolveCache(dir: File): PackageCache {
        val cacheFile = dir.resolve("cache.json")

        if (!cacheFile.exists() || !cacheFile.isFile) {
            return PackageCache()
        }

        return runCatching {
            json.decodeFromString<PackageCache>(cacheFile.readText())
        }
            .getOrElse { PackageCache() }
    }

    private fun writeCache(dir: File, cache: PackageCache) {
        val cacheFile = dir.resolve("cache.json")
        cacheFile.writeText(json.encodeToString(cache))
    }

    suspend fun invalidateSize(pkg: ThemePackage) {
        if (pkg is StoreTheme) return

        withContext(Dispatchers.IO) {
            val dir = themeDir().resolve(pkg.id)
            val cache = resolveCache(dir)
            val newSize = calcSize(dir)
            writeCache(dir, cache.copy(size = newSize))

            withContext(Dispatchers.Main) { localThemes[pkg.id]?.size = newSize }
        }
    }

    suspend fun installTheme(file: File) {
        withContext(Dispatchers.IO) {
            val tempDir = File(application!!.cacheDir, "theme_temp_${System.currentTimeMillis()}")
            tempDir.mkdirs()

            try {
                if (file.extension == "json") {
                    // Legacy single-file JSON
                    val manifest = validateManifestJson(file.readText())
                    manifest?.let { installThemeFromData(it, null) }
                    return@withContext
                }

                XedPackage.extract(file, tempDir)

                val manifestFile = File(tempDir, "manifest.json")
                val themeFile = File(tempDir, "theme.json")

                val jsonText =
                    when {
                        manifestFile.exists() -> manifestFile.readText()
                        themeFile.exists() -> themeFile.readText()
                        else -> {
                            withContext(Dispatchers.Main) { toast("Neither manifest.json nor theme.json found") }
                            return@withContext
                        }
                    }

                jsonText.let {
                    val manifest = validateManifestJson(it) ?: return@let
                    installThemeFromData(manifest, tempDir)
                }
            } catch (e: Exception) {
                errorDialog(e)
            } finally {
                tempDir.deleteRecursively()
            }
        }
    }

    private fun extractThemeUrl(rawInput: String): String {
        val trimmed = rawInput.trim()
        val httpMatch = Regex("https?://[^\\s\"'<>]+").find(trimmed)
        if (httpMatch != null) {
            return httpMatch.value.trimEnd('/', '.', ',', ';', ')')
        }
        val ghNoScheme = Regex("(?:www\\.)?github\\.com/[^\\s\"'<>]+").find(trimmed)
        if (ghNoScheme != null) {
            return "https://" + ghNoScheme.value.trimEnd('/', '.', ',', ';', ')')
        }
        return trimmed
    }

    suspend fun installThemeFromUrl(rawUrl: String): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val url = extractThemeUrl(rawUrl)
                require(url.startsWith("http://") || url.startsWith("https://")) {
                    strings.omarchy_err_invalid_url.getString()
                }

                val tempDir = File(application!!.cacheDir, "theme_url_${System.currentTimeMillis()}").apply { mkdirs() }
                try {
                    val candidateUrls = buildCandidateUrls(url)
                    val downloadedFile = downloadFirstAvailable(candidateUrls, tempDir)
                        ?: error(strings.omarchy_err_download_theme.getString())

                    val lowerUrl = url.lowercase().substringBefore('?')
                    val installedId =
                        when {
                            lowerUrl.endsWith(".json") -> {
                                val manifest = json.decodeFromString<ThemeManifest>(downloadedFile.readText())
                                finishThemeInstall(manifest, null)
                                manifest.id
                            }
                            lowerUrl.endsWith(".toml") -> {
                                val slug = deriveSlugFromUrl(url)
                                val targetDir = sandboxHomeDir().resolve(".config/omarchy/themes/$slug").apply { mkdirs() }
                                downloadedFile.copyTo(targetDir.resolve("colors.toml"), overwrite = true)
                                slug
                            }
                            else -> {
                                val extractDir = File(tempDir, "extracted").apply { mkdirs() }
                                unzipSafely(downloadedFile, extractDir)

                                val themeRoot =
                                    findThemeRoot(extractDir)
                                        ?: error(strings.omarchy_err_no_theme_manifest.getString())

                                val manifestFile = themeRoot.resolve("manifest.json").takeIf { it.isFile }
                                if (manifestFile != null) {
                                    val manifest = json.decodeFromString<ThemeManifest>(manifestFile.readText())
                                    finishThemeInstall(manifest, themeRoot)
                                    manifest.id
                                } else {
                                    val slug = deriveSlugFromUrl(url)
                                    val targetDir = sandboxHomeDir().resolve(".config/omarchy/themes/$slug")
                                    if (targetDir.exists()) targetDir.deleteRecursively()
                                    targetDir.mkdirs()
                                    themeRoot.copyRecursively(targetDir, overwrite = true)
                                    slug
                                }
                            }
                        }

                    indexLocalThemes()
                    installedId
                } finally {
                    tempDir.deleteRecursively()
                }
            }
        }

    private fun buildCandidateUrls(url: String): List<String> {
        val clean = url.trimEnd('/')
        val lower = clean.lowercase().substringBefore('?')
        if (lower.endsWith(".zip") || lower.endsWith(".json") || lower.endsWith(".toml")) {
            return listOf(clean)
        }
        val ghRepoMatch = Regex("^https?://github\\.com/([^/]+)/([^/]+?)(?:\\.git)?(?:/tree/([^/]+))?/?$").find(clean)
        if (ghRepoMatch != null) {
            val owner = ghRepoMatch.groupValues[1]
            val repo = ghRepoMatch.groupValues[2]
            val branch = ghRepoMatch.groupValues[3]
            return if (branch.isNotBlank()) {
                listOf("https://github.com/$owner/$repo/archive/refs/heads/$branch.zip")
            } else {
                listOf(
                    "https://github.com/$owner/$repo/archive/refs/heads/main.zip",
                    "https://github.com/$owner/$repo/archive/refs/heads/master.zip",
                )
            }
        }
        return listOf(clean)
    }

    private fun deriveSlugFromUrl(url: String): String {
        val clean = url.trimEnd('/').substringBefore('?').removeSuffix(".git")
        val ghMatch = Regex("^https?://github\\.com/[^/]+/([^/]+)").find(clean)
        val rawName =
            ghMatch?.groupValues?.getOrNull(1)
                ?: clean.substringAfterLast('/').substringBeforeLast('.').ifBlank { "omarchy-theme" }
        return rawName.lowercase().replace(Regex("[^a-z0-9_-]"), "-").trim('-').ifBlank { "omarchy-theme" }
    }

    private fun downloadFirstAvailable(urls: List<String>, tempDir: File): File? {
        for (candidate in urls) {
            val req = Request.Builder().url(candidate).build()
            val ok =
                runCatching {
                    okHttpClient.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) return@use null
                        val body = resp.body ?: return@use null
                        val ext =
                            when {
                                candidate.lowercase().endsWith(".json") -> "json"
                                candidate.lowercase().endsWith(".toml") -> "toml"
                                else -> "zip"
                            }
                        val outFile = File(tempDir, "download.$ext")
                        body.byteStream().use { input ->
                            FileOutputStream(outFile).use { output -> input.copyTo(output) }
                        }
                        outFile
                    }
                }.getOrNull()
            if (ok != null && ok.length() > 0L) return ok
        }
        return null
    }

    private fun unzipSafely(zipFile: File, destDir: File) {
        val destCanonical = destDir.canonicalPath + File.separator
        ZipInputStream(zipFile.inputStream().buffered()).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                val outFile = File(destDir, entry.name)
                val outCanonical = outFile.canonicalPath
                if (!outCanonical.startsWith(destCanonical) && outCanonical != destDir.canonicalPath) {
                    throw SecurityException(strings.omarchy_err_zip_entry.getFilledString(entry.name))
                }
                if (entry.isDirectory) {
                    outFile.mkdirs()
                } else {
                    outFile.parentFile?.mkdirs()
                    FileOutputStream(outFile).use { fos -> zis.copyTo(fos) }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
    }

    private fun stripTomlComment(line: String): String {
        var inDouble = false
        var inSingle = false
        for (i in line.indices) {
            val c = line[i]
            when {
                c == '"' && !inSingle -> inDouble = !inDouble
                c == '\'' && !inDouble -> inSingle = !inSingle
                c == '#' && !inDouble && !inSingle -> return line.substring(0, i)
            }
        }
        return line
    }

    private fun findThemeRoot(dir: File): File? {
        val markers = setOf("colors.toml", "manifest.json", "theme.json", "alacritty.toml", "kitty.conf", "ghostty.conf")
        if (markers.any { dir.resolve(it).isFile }) return dir
        val children = dir.listFiles()?.filter { it.isDirectory }.orEmpty()
        for (child in children) {
            if (markers.any { child.resolve(it).isFile }) return child
        }
        for (child in children) {
            findThemeRoot(child)?.let { return it }
        }
        return null
    }

    private fun buildOmarchyTokenColors(kv: Map<String, String>): KJsonElement? {
        val map =
            buildMap {
                kv["color8"]?.let { put("comment", it) }
                kv["color5"]?.let { put("keyword", it) }
                kv["color2"]?.let { put("string", it) }
                kv["color4"]?.let { put("entity.name.function", it) }
                kv["color3"]?.let { put("constant.numeric", it) }
                kv["color6"]?.let { put("entity.name.type", it) }
                kv["color1"]?.let { put("variable", it) }
            }
        if (map.isEmpty()) return null
        val entries = map.entries.joinToString(",") { (k, v) -> "\"$k\":\"$v\"" }
        return runCatching { json.parseToJsonElement("{$entries}") }.getOrNull()
    }

    fun syncCurrentOmarchyState(themeId: String, wallpaperPath: String? = null) {
        launch(Dispatchers.IO) {
            runCatching {
                val home = sandboxHomeDir()
                val currentDir = home.resolve(".config/omarchy/current").apply { mkdirs() }
                val stateDir = home.resolve(".local/state/omarchy/current").apply { mkdirs() }
                stateDir.resolve("theme.name").writeText(themeId)

                val local = localThemes[themeId]
                val themeLink = currentDir.resolve("theme")
                if (local != null) {
                    val target = File(local.installPath)
                    if (target.isDirectory) {
                        themeLink.delete()
                        runCatching { android.system.Os.symlink(target.absolutePath, themeLink.absolutePath) }
                    }
                }

                val holder = loadedThemes.find { it.id == themeId }
                val bgPath =
                    wallpaperPath?.takeIf { it.isNotBlank() && File(it).isFile }
                        ?: holder?.backgrounds?.firstOrNull { File(it).isFile }
                val bgLink = currentDir.resolve("background")
                if (bgPath != null) {
                    bgLink.delete()
                    runCatching { android.system.Os.symlink(bgPath, bgLink.absolutePath) }
                }
            }
        }
    }

    suspend fun fetchOmarchyStoreThemes(query: String = "", page: Int = 1): List<OmarchyStoreItem> =
        withContext(Dispatchers.IO) {
            val featured =
                listOf(
                    OmarchyStoreItem(
                        id = "omarchy-harbordark-theme",
                        name = "Harbor Dark",
                        owner = "HANCORE-linux",
                        repoUrl = "https://github.com/HANCORE-linux/omarchy-harbordark-theme",
                        description = "Harbor Dark theme for Omarchy with colors.toml & wallpapers",
                    ),
                    OmarchyStoreItem(
                        id = "omarchy-diablo-dreams-theme",
                        name = "Diablo Dreams",
                        owner = "dhh",
                        repoUrl = "https://github.com/dhh/omarchy-diablo-dreams-theme",
                        description = "Official Omarchy theme by DHH in cream & bronze tones",
                    ),
                    OmarchyStoreItem(
                        id = "omarchy-miasma-theme",
                        name = "Miasma",
                        owner = "OldJobobo",
                        repoUrl = "https://github.com/OldJobobo/omarchy-miasma-theme",
                        description = "Organic dark Miasma palette for Omarchy",
                    ),
                    OmarchyStoreItem(
                        id = "omarchy-cobalt2-theme",
                        name = "Cobalt2",
                        owner = "hoblin",
                        repoUrl = "https://github.com/hoblin/omarchy-cobalt2-theme",
                        description = "Deep blue & gold inspired by Cobalt2",
                    ),
                    OmarchyStoreItem(
                        id = "omarchy-rose-pine-moon-theme",
                        name = "Rosé Pine Moon",
                        owner = "Memnoc",
                        repoUrl = "https://github.com/Memnoc/omarchy-rose-pine-moon-theme",
                        description = "Rosé Pine Moon variant adapted for Omarchy",
                    ),
                    OmarchyStoreItem(
                        id = "omarchy-forest-night-theme",
                        name = "Forest Night",
                        owner = "ForrestKnight",
                        repoUrl = "https://github.com/ForrestKnight/omarchy-forest-night-theme",
                        description = "Slate blue with forest green and amber",
                    ),
                    OmarchyStoreItem(
                        id = "omarchy-gold-rush-theme",
                        name = "Gold Rush",
                        owner = "tahayvr",
                        repoUrl = "https://github.com/tahayvr/omarchy-gold-rush-theme",
                        description = "Gold Rush theme for Omarchy by tahayvr",
                    ),
                )

            val trimmed = query.trim()
            val searchExpr =
                if (trimmed.isEmpty()) "omarchy+theme+in:name"
                else java.net.URLEncoder.encode("omarchy $trimmed theme", "UTF-8")
            val apiUrl =
                "https://api.github.com/search/repositories?q=$searchExpr&sort=stars&order=desc&per_page=50&page=$page"

            val remote =
                runCatching {
                    val req =
                        Request.Builder()
                            .url(apiUrl)
                            .header("Accept", "application/vnd.github+json")
                            .header("User-Agent", "Armacy-Android")
                            .build()
                    okHttpClient.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) return@use emptyList()
                        val body = resp.body.string()
                        val root = org.json.JSONObject(body)
                        val items = root.optJSONArray("items") ?: return@use emptyList()
                        buildList {
                            for (i in 0 until items.length()) {
                                val obj = items.optJSONObject(i) ?: continue
                                val repoName = obj.optString("name")
                                if (repoName.contains("marketplace", ignoreCase = true) ||
                                    repoName.contains("plugin", ignoreCase = true)
                                ) {
                                    continue
                                }
                                val owner = obj.optJSONObject("owner")?.optString("login").orEmpty()
                                val htmlUrl = obj.optString("html_url")
                                val defaultBranch = obj.optString("default_branch").ifBlank { "main" }
                                if (repoName.isBlank() || htmlUrl.isBlank()) continue
                                val displayName =
                                    repoName
                                        .removePrefix("omarchy-")
                                        .removeSuffix("-theme")
                                        .replace('-', ' ')
                                        .replace('_', ' ')
                                        .split(' ')
                                        .filter { it.isNotBlank() }
                                        .joinToString(" ") { w ->
                                            w.replaceFirstChar { c -> c.uppercase() }
                                        }
                                        .ifBlank { repoName }
                                add(
                                    OmarchyStoreItem(
                                        id = repoName.lowercase().replace(Regex("[^a-z0-9_-]"), "-"),
                                        name = displayName,
                                        owner = owner,
                                        repoUrl = htmlUrl,
                                        description = obj.optString("description").takeIf { it != "null" }.orEmpty(),
                                        stars = obj.optInt("stargazers_count", 0),
                                        defaultBranch = defaultBranch,
                                    )
                                )
                            }
                        }
                    }
                }.getOrDefault(emptyList())

            if (remote.isNotEmpty()) {
                remote
            } else if (page > 1) {
                emptyList()
            } else if (trimmed.isEmpty()) {
                featured
            } else {
                featured.filter {
                    it.name.contains(trimmed, ignoreCase = true) ||
                        it.owner.contains(trimmed, ignoreCase = true) ||
                        it.description.contains(trimmed, ignoreCase = true)
                }
            }
        }

    private val previewCache = mutableMapOf<String, OmarchyThemePreview>()
    private val imageBitmapCache = android.util.LruCache<String, android.graphics.Bitmap>(24)

    suspend fun fetchOmarchyThemePreview(item: OmarchyStoreItem): OmarchyThemePreview =
        withContext(Dispatchers.IO) {
            previewCache[item.repoUrl]?.let { return@withContext it }

            val ghMatch = Regex("^https?://github\\.com/([^/]+)/([^/]+)").find(item.repoUrl)
            val owner = ghMatch?.groupValues?.getOrNull(1) ?: item.owner
            val repo = ghMatch?.groupValues?.getOrNull(2) ?: item.id
            val branches = listOf(item.defaultBranch, "main", "master").distinct()

            var tomlRaw: String? = null
            var usedBranch = item.defaultBranch
            for (br in branches) {
                val rawUrl = "https://raw.githubusercontent.com/$owner/$repo/$br/colors.toml"
                val text =
                    runCatching {
                        val req = Request.Builder().url(rawUrl).header("User-Agent", "Armacy-Android").build()
                        okHttpClient.newCall(req).execute().use { resp ->
                            if (resp.isSuccessful) resp.body.string() else null
                        }
                    }.getOrNull()
                if (!text.isNullOrBlank()) {
                    tomlRaw = text
                    usedBranch = br
                    break
                }
            }

            val kv = mutableMapOf<String, String>()
            if (!tomlRaw.isNullOrBlank()) {
                var section = ""
                val ansiNames = listOf("black", "red", "green", "yellow", "blue", "magenta", "cyan", "white")
                tomlRaw.lineSequence().forEach { line ->
                    val clean = stripTomlComment(line).trim()
                    if (clean.isEmpty()) return@forEach
                    if (clean.startsWith("[") && clean.endsWith("]")) {
                        section = clean.removeSurrounding("[", "]").trim().lowercase()
                        return@forEach
                    }
                    val eq = clean.indexOf('=')
                    if (eq > 0) {
                        val k = clean.substring(0, eq).trim().removeSurrounding("\"").removeSurrounding("'").lowercase()
                        val v = clean.substring(eq + 1).trim().removeSurrounding("\"").removeSurrounding("'")
                        val hex = if (v.startsWith("0x", true)) "#${v.substring(2)}" else v
                        if (hex.startsWith("#") && (hex.length == 4 || hex.length == 7 || hex.length == 9)) {
                            val mapped =
                                when (section) {
                                    "normal", "colors.normal" -> ansiNames.indexOf(k).let { if (it >= 0) "color$it" else k }
                                    "bright", "colors.bright" -> ansiNames.indexOf(k).let { if (it >= 0) "color${it + 8}" else k }
                                    else -> k
                                }
                            kv[mapped] = hex
                        }
                    }
                }
            }

            val bg = kv["background"] ?: kv["bg"]
            val fg = kv["foreground"] ?: kv["fg"]
            val accent = kv["accent"] ?: kv["primary"] ?: kv["color4"]
            val palette =
                listOfNotNull(
                    bg,
                    accent,
                    kv["color1"],
                    kv["color2"],
                    kv["color3"],
                    kv["color4"],
                    kv["color5"],
                    kv["color6"],
                ).distinct()

            var previewImgUrl: String? = null
            val imageExts = setOf("png", "jpg", "jpeg", "webp")
            val bgContentsUrl = "https://api.github.com/repos/$owner/$repo/contents/backgrounds?ref=$usedBranch"
            previewImgUrl =
                runCatching {
                    val req =
                        Request.Builder()
                            .url(bgContentsUrl)
                            .header("Accept", "application/vnd.github+json")
                            .header("User-Agent", "Armacy-Android")
                            .build()
                    okHttpClient.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) return@use null
                        val arr = org.json.JSONArray(resp.body.string())
                        for (i in 0 until arr.length()) {
                            val f = arr.optJSONObject(i) ?: continue
                            val name = f.optString("name").lowercase()
                            if (imageExts.any { name.endsWith(".$it") }) {
                                val dl = f.optString("download_url")
                                if (dl.isNotBlank()) return@use dl
                            }
                        }
                        null
                    }
                }.getOrNull()

            if (previewImgUrl == null) {
                for (candidate in listOf("preview.png", "preview.jpg", "screenshot.png")) {
                    val rawPreview = "https://raw.githubusercontent.com/$owner/$repo/$usedBranch/$candidate"
                    val exists =
                        runCatching {
                            val req = Request.Builder().url(rawPreview).head().header("User-Agent", "Armacy-Android").build()
                            okHttpClient.newCall(req).execute().use { it.isSuccessful }
                        }.getOrDefault(false)
                    if (exists) {
                        previewImgUrl = rawPreview
                        break
                    }
                }
            }

            OmarchyThemePreview(
                background = bg,
                foreground = fg,
                accent = accent,
                palette = palette,
                previewImageUrl = previewImgUrl,
            ).also { previewCache[item.repoUrl] = it }
        }

    suspend fun loadPreviewBitmap(url: String): android.graphics.Bitmap? =
        withContext(Dispatchers.IO) {
            imageBitmapCache.get(url)?.let { return@withContext it }
            runCatching {
                val req = Request.Builder().url(url).header("User-Agent", "Armacy-Android").build()
                okHttpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val bytes = resp.body.bytes()
                    val opts =
                        android.graphics.BitmapFactory.Options().apply {
                            inJustDecodeBounds = true
                        }
                    android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
                    var sample = 1
                    while (opts.outWidth / sample > 640 || opts.outHeight / sample > 400) {
                        sample *= 2
                    }
                    val decodeOpts =
                        android.graphics.BitmapFactory.Options().apply {
                            inSampleSize = sample
                        }
                    android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)?.also { bmp ->
                        imageBitmapCache.put(url, bmp)
                    }
                }
            }.getOrNull()
        }

    @OptIn(ExperimentalSerializationApi::class)
    internal fun validateManifestJson(text: String): ThemeManifest? {
        return runCatching {
            json.decodeFromString<ThemeManifest>(text)
        }
            .getOrElse { e ->
                if (e is MissingFieldException) {
                    val fields = e.missingFields.joinToString("\n") { "• $it" }
                    dialogRes(
                        SettingsActivity.instance,
                        strings.theme_install_failed.getString(),
                        strings.manifest_missing_fields.getFilledString(fields),
                        cancelable = false,
                    )
                    return null
                }
                dialogRes(
                    SettingsActivity.instance,
                    strings.theme_install_failed.getString(),
                    e.localizedMessage ?: strings.unknown_err.getString(),
                    cancelable = false,
                )
                return null
            }
    }

    private suspend fun installThemeFromData(manifest: ThemeManifest, sourceDir: File?) =
        withContext(Dispatchers.IO) {
            val packageName = application!!.packageName
            val packageManager = application!!.packageManager
            val currentVersionCode = PackageInfoCompat.getLongVersionCode(packageManager.getPackageInfo(packageName, 0))

            if (manifest.minAppVersion != null && manifest.minAppVersion.toLong() > currentVersionCode) {
                dialogRes(
                    activity = SettingsActivity.instance,
                    title = strings.warning.getString(),
                    msg = strings.incompatible_theme_warning.getString(),
                    cancelRes = strings.cancel,
                    okRes = strings.continue_action,
                    onOk = {
                        launch(Dispatchers.IO) {
                            finishThemeInstall(manifest, sourceDir)
                            indexLocalThemes()
                        }
                    },
                )
                return@withContext
            }

            finishThemeInstall(manifest, sourceDir)
            indexLocalThemes()
        }

    private suspend fun finishThemeInstall(manifest: ThemeManifest, sourceDir: File?) {
        val installDir = themeDir().childSafe(manifest.id).also { if (!it.exists()) it.mkdirs() }

        var oldCreatedAt: Long? = null
        if (installDir.exists()) {
            oldCreatedAt = resolveCache(installDir).createdAt
        }

        val manifestFile = installDir.resolve("manifest.json")
        manifestFile.writeText(json.encodeToString<ThemeManifest>(manifest))

        sourceDir?.listFiles()?.forEach { file ->
            if (file.name != "manifest.json") {
                file.copyRecursively(installDir.resolve(file.name), overwrite = true)
            }
        }

        val size = calcSize(installDir)
        val newCache =
            PackageCache(
                createdAt = oldCreatedAt ?: System.currentTimeMillis(),
                updatedAt = System.currentTimeMillis(),
                size = size,
            )
        writeCache(installDir, newCache)
    }

    suspend fun indexStoreThemes() =
        withContext(Dispatchers.IO) {
            val themesList = runCatching { StoreManager.fetchThemes() }.getOrNull() ?: return@withContext
            val newThemes = themesList.associateBy({ it.id }, { StoreTheme(it) })
            withContext(Dispatchers.Main) {
                storeThemes.clear()
                storeThemes.putAll(newThemes)
            }
        }

    @Suppress("DEPRECATION") // migration path uses deprecated legacy theme APIs
    suspend fun indexLocalThemes() = mutex.withLock {
        withContext(Dispatchers.IO) {
            val themeDir = themeDir()
            if (themeDir.exists()) {
                migrateOldThemes(themeDir)
            }

            val newLocalThemes = mutableMapOf<String, LocalTheme>()
            val newLoadedThemes = mutableListOf<ThemeHolder>()

            val searchRoots =
                listOf(
                    themeDir,
                    sandboxHomeDir().resolve(".config/armacy/themes"),
                    sandboxHomeDir().resolve(".config/omarchy/themes"),
                    sandboxHomeDir().resolve(".config/omarchy-themes"),
                    sandboxHomeDir().resolve(".config/omalauncher/themes"),
                )

            fun normalizeHex(value: String?): String? {
                val v = value?.trim()?.removeSurrounding("\"")?.removeSurrounding("'") ?: return null
                if (v.isEmpty()) return null
                val normalized = if (v.startsWith("0x", ignoreCase = true)) "#${v.substring(2)}" else v
                if (!normalized.startsWith("#")) return null
                if (normalized.length == 4) {
                    val r = normalized[1]
                    val g = normalized[2]
                    val b = normalized[3]
                    return "#$r$r$g$g$b$b"
                }
                return normalized.takeIf { it.length == 7 || it.length == 9 }
            }

            fun parseFlexibleThemeManifest(dir: File, file: File): ThemeManifest? {
                val raw = file.readText()
                if (file.name.equals("colors.toml", ignoreCase = true) || file.extension.equals("toml", ignoreCase = true)) {
                    val kv = mutableMapOf<String, String>()
                    var section = ""
                    val ansiNames = listOf("black", "red", "green", "yellow", "blue", "magenta", "cyan", "white")
                    raw.lineSequence().forEach { line ->
                        val clean = stripTomlComment(line).trim()
                        if (clean.isEmpty()) return@forEach
                        if (clean.startsWith("[") && clean.endsWith("]")) {
                            section = clean.removeSurrounding("[", "]").trim().lowercase()
                            return@forEach
                        }
                        val eq = clean.indexOf('=')
                        if (eq > 0) {
                            val k = clean.substring(0, eq).trim().removeSurrounding("\"").removeSurrounding("'")
                            val v = clean.substring(eq + 1).trim().removeSurrounding("\"").removeSurrounding("'")
                            if (k.isNotEmpty() && v.isNotEmpty()) {
                                val keyLower = k.lowercase()
                                val mappedKey =
                                    when (section) {
                                        "normal", "colors.normal" -> {
                                            val idx = ansiNames.indexOf(keyLower)
                                            if (idx >= 0) "color$idx" else keyLower
                                        }
                                        "bright", "colors.bright" -> {
                                            val idx = ansiNames.indexOf(keyLower)
                                            if (idx >= 0) "color${idx + 8}" else keyLower
                                        }
                                        else -> keyLower
                                    }
                                kv[mappedKey] = normalizeHex(v) ?: v
                            }
                        }
                    }
                    if (kv.isEmpty()) return null
                    val id = dir.name.lowercase().replace(Regex("[^a-z0-9_-]"), "-")
                    val isLight = dir.resolve("light.mode").isFile
                    val bg = normalizeHex(kv["background"] ?: kv["bg"]) ?: if (isLight) "#EEF1F7" else "#161A24"
                    val fg = normalizeHex(kv["foreground"] ?: kv["fg"]) ?: if (isLight) "#161A24" else "#C0CAF5"
                    val accent = normalizeHex(kv["accent"] ?: kv["primary"] ?: kv["color4"]) ?: "#7AA2F7"
                    val secondary = normalizeHex(kv["color5"] ?: kv["color2"]) ?: accent
                    val tertiary = normalizeHex(kv["color6"] ?: kv["color14"]) ?: accent
                    val errorColor = normalizeHex(kv["color1"] ?: kv["color9"]) ?: "#F7768E"
                    val selBg = normalizeHex(kv["selection_background"])
                    val selFg = normalizeHex(kv["selection_foreground"])
                    val term =
                        kv.entries
                            .mapNotNull { (k, v) ->
                                if (k in listOf("background", "foreground", "cursor") || k.startsWith("color")) {
                                    normalizeHex(v)?.let { hex -> k to hex }
                                } else null
                            }
                            .toMap()
                    val palette =
                        ThemePaletteNew(
                            baseColors =
                                BaseColors(
                                    primary = accent,
                                    onPrimary = bg,
                                    primaryContainer = selBg ?: normalizeHex(kv["color0"]) ?: bg,
                                    onPrimaryContainer = selFg ?: fg,
                                    secondary = secondary,
                                    onSecondary = bg,
                                    tertiary = tertiary,
                                    onTertiary = bg,
                                    error = errorColor,
                                    onError = bg,
                                    background = bg,
                                    onBackground = fg,
                                    surface = normalizeHex(kv["surface"]) ?: bg,
                                    onSurface = fg,
                                    surfaceVariant = normalizeHex(kv["color8"]) ?: normalizeHex(kv["color0"]) ?: bg,
                                    onSurfaceVariant = normalizeHex(kv["color7"]) ?: fg,
                                    surfaceDim = bg,
                                    surfaceBright = normalizeHex(kv["color8"]) ?: bg,
                                    surfaceContainerLowest = bg,
                                    surfaceContainerLow = normalizeHex(kv["color0"]) ?: bg,
                                    surfaceContainer = normalizeHex(kv["surfacecontainer"] ?: kv["color0"]) ?: bg,
                                    surfaceContainerHigh = normalizeHex(kv["color8"]) ?: normalizeHex(kv["color0"]) ?: bg,
                                    surfaceContainerHighest = normalizeHex(kv["color8"]) ?: normalizeHex(kv["color0"]) ?: bg,
                                    outline = normalizeHex(kv["color8"]) ?: fg,
                                    outlineVariant = normalizeHex(kv["border"] ?: kv["color8"]) ?: "#292E42",
                                ),
                            terminalColors = term.ifEmpty { null },
                            tokenColors = buildOmarchyTokenColors(kv),
                        )
                    return ThemeManifest(
                        id = id,
                        name = kv["name"] ?: dir.name,
                        version = "1.0.0",
                        light = palette,
                        dark = palette,
                    )
                }

                if (file.name.equals("kitty.conf", ignoreCase = true) || file.name.equals("ghostty.conf", ignoreCase = true)) {
                    val kv = mutableMapOf<String, String>()
                    raw.lineSequence().forEach { line ->
                        val clean = stripTomlComment(line).trim()
                        if (clean.isEmpty()) return@forEach
                        if (file.name.equals("ghostty.conf", ignoreCase = true) && clean.startsWith("palette")) {
                            val rhs = clean.substringAfter('=').trim()
                            val idx = rhs.substringBefore('=').trim()
                            val hex = normalizeHex(rhs.substringAfter('=').trim())
                            if (idx.toIntOrNull() != null && hex != null) kv["color$idx"] = hex
                        } else {
                            val parts =
                                if (clean.contains('=')) {
                                    listOf(clean.substringBefore('=').trim(), clean.substringAfter('=').trim())
                                } else {
                                    clean.split(Regex("\\s+"), limit = 2)
                                }
                            if (parts.size == 2) {
                                val k = parts[0].lowercase()
                                val hex = normalizeHex(parts[1])
                                if (hex != null) {
                                    when (k) {
                                        "cursor-color" -> kv["cursor"] = hex
                                        else -> kv[k] = hex
                                    }
                                }
                            }
                        }
                    }
                    if (kv.isEmpty()) return null
                    val id = dir.name.lowercase().replace(Regex("[^a-z0-9_-]"), "-")
                    val isLight = dir.resolve("light.mode").isFile
                    val bg = kv["background"] ?: if (isLight) "#EEF1F7" else "#161A24"
                    val fg = kv["foreground"] ?: if (isLight) "#161A24" else "#C0CAF5"
                    val accent = kv["accent"] ?: kv["color4"] ?: "#7AA2F7"
                    val palette =
                        ThemePaletteNew(
                            baseColors =
                                BaseColors(
                                    primary = accent,
                                    onPrimary = bg,
                                    primaryContainer = kv["color0"] ?: bg,
                                    onPrimaryContainer = fg,
                                    secondary = kv["color5"] ?: kv["color2"] ?: accent,
                                    onSecondary = bg,
                                    tertiary = kv["color6"] ?: accent,
                                    onTertiary = bg,
                                    error = kv["color1"] ?: "#F7768E",
                                    onError = bg,
                                    background = bg,
                                    onBackground = fg,
                                    surface = bg,
                                    onSurface = fg,
                                    surfaceVariant = kv["color8"] ?: kv["color0"] ?: bg,
                                    onSurfaceVariant = kv["color7"] ?: fg,
                                    surfaceDim = bg,
                                    surfaceBright = kv["color8"] ?: bg,
                                    surfaceContainerLowest = bg,
                                    surfaceContainerLow = kv["color0"] ?: bg,
                                    surfaceContainer = kv["color0"] ?: bg,
                                    surfaceContainerHigh = kv["color8"] ?: kv["color0"] ?: bg,
                                    surfaceContainerHighest = kv["color8"] ?: kv["color0"] ?: bg,
                                    outline = kv["color8"] ?: fg,
                                    outlineVariant = kv["color8"] ?: "#292E42",
                                ),
                            terminalColors = kv.filterKeys { it in listOf("background", "foreground", "cursor") || it.startsWith("color") }.ifEmpty { null },
                            tokenColors = buildOmarchyTokenColors(kv),
                        )
                    return ThemeManifest(
                        id = id,
                        name = dir.name,
                        version = "1.0.0",
                        light = palette,
                        dark = palette,
                    )
                }

                val obj = org.json.JSONObject(raw)
                val fallbackId = dir.name.ifBlank { file.nameWithoutExtension }.lowercase().replace(Regex("[^a-z0-9_-]"), "-")
                val id = obj.optString("id").trim().ifEmpty { fallbackId }
                val name = obj.optString("name").trim().ifEmpty { dir.name.ifBlank { file.nameWithoutExtension } }
                val version = obj.optString("version").trim().ifEmpty { "1.0.0" }
                val authorObj = obj.optJSONObject("author")
                val authorName = authorObj?.optString("displayName")?.trim()?.ifEmpty { null }
                    ?: authorObj?.optString("name")?.trim()?.ifEmpty { null }
                    ?: obj.optString("author").trim().ifEmpty { null }
                val author = if (authorName != null) com.rk.extension.model.PackageAuthor(displayName = authorName) else com.rk.extension.model.PackageAuthor.UNKNOWN

                fun parsePaletteObj(p: org.json.JSONObject?, termObj: org.json.JSONObject?): ThemePaletteNew? {
                    if (p == null && termObj == null) return null
                    val bc = p?.optJSONObject("baseColors") ?: p
                    val baseColors = bc?.let {
                        BaseColors(
                            primary = it.optString("primary").ifEmpty { it.optString("accent").ifEmpty { null } },
                            onPrimary = it.optString("onPrimary").ifEmpty { null },
                            secondary = it.optString("secondary").ifEmpty { null },
                            tertiary = it.optString("tertiary").ifEmpty { null },
                            error = it.optString("error").ifEmpty { null },
                            background = it.optString("background").ifEmpty { it.optString("bg").ifEmpty { null } },
                            onBackground = it.optString("onBackground").ifEmpty { it.optString("foreground").ifEmpty { null } },
                            surface = it.optString("surface").ifEmpty { it.optString("background").ifEmpty { null } },
                            onSurface = it.optString("onSurface").ifEmpty { it.optString("foreground").ifEmpty { null } },
                            surfaceVariant = it.optString("surfaceVariant").ifEmpty { null },
                            onSurfaceVariant = it.optString("onSurfaceVariant").ifEmpty { null },
                            outline = it.optString("outline").ifEmpty { null },
                            outlineVariant = it.optString("outlineVariant").ifEmpty { it.optString("border").ifEmpty { null } },
                            surfaceContainer = it.optString("surfaceContainer").ifEmpty { null },
                            surfaceContainerHigh = it.optString("surfaceContainerHigh").ifEmpty { null },
                        )
                    }
                    val tSource = p?.optJSONObject("terminalColors") ?: termObj
                    val termMap = tSource?.let { t ->
                        buildMap {
                            val keys = t.keys()
                            while (keys.hasNext()) {
                                val k = keys.next()
                                val v = t.optString(k)
                                if (v.isNotBlank()) put(k, v)
                            }
                        }.ifEmpty { null }
                    }
                    return ThemePaletteNew(baseColors = baseColors, terminalColors = termMap)
                }

                val darkPalette = parsePaletteObj(
                    obj.optJSONObject("dark") ?: obj.optJSONObject("darkScheme") ?: obj.optJSONObject("colors") ?: obj.optJSONObject("palette"),
                    obj.optJSONObject("darkTerminalColors") ?: obj.optJSONObject("terminalColors"),
                )
                val lightPalette = parsePaletteObj(
                    obj.optJSONObject("light") ?: obj.optJSONObject("lightScheme"),
                    obj.optJSONObject("lightTerminalColors"),
                )
                if (darkPalette == null && lightPalette == null) return null
                return ThemeManifest(
                    id = id,
                    name = name,
                    author = author,
                    version = version,
                    description = obj.optString("description").ifEmpty { null },
                    dark = darkPalette,
                    light = lightPalette,
                )
            }

            fun scanBackgrounds(dir: File): List<String> {
                val imageExts = setOf("png", "jpg", "jpeg", "webp")
                val bgDirs = listOf(dir.resolve("backgrounds"), dir.resolve("wallpapers"))
                return bgDirs
                    .filter { it.isDirectory }
                    .flatMap { sub -> sub.listFiles()?.toList().orEmpty() }
                    .filter { it.isFile && it.extension.lowercase() in imageExts }
                    .sortedBy { it.name.lowercase() }
                    .map { it.absolutePath }
            }

            data class ParsedThemeExtras(
                val rounding: Int = 0,
                val borderSize: Int = 1,
                val opacityPercent: Int? = null,
                val blurDp: Int? = null,
            )

            fun parseThemeGeometry(dir: File): ParsedThemeExtras {
                var rounding = 0
                var borderSize = 1
                var opacityPercent: Int? = null
                var blurDp: Int? = null
                val confFiles =
                    listOf(
                        dir.resolve("hyprland.conf"),
                        dir.resolve("shell.toml"),
                        dir.resolve("alacritty.toml"),
                        dir.resolve("kitty.conf"),
                        dir.resolve("ghostty.conf"),
                    )
                confFiles.filter { it.isFile }.forEach { f ->
                    runCatching {
                        var inBlurBlock = false
                        f.readText().lineSequence().forEach { line ->
                            val clean = stripTomlComment(line).trim()
                            if (clean.isEmpty()) return@forEach
                            if (clean.startsWith("blur") && clean.contains("{")) {
                                inBlurBlock = true
                                return@forEach
                            }
                            if (inBlurBlock && clean == "}") {
                                inBlurBlock = false
                                return@forEach
                            }
                            val parts =
                                if (clean.contains('=')) {
                                    listOf(clean.substringBefore('=').trim(), clean.substringAfter('=').trim())
                                } else {
                                    clean.split(Regex("\\s+"), limit = 2)
                                }
                            if (parts.size == 2) {
                                val k = parts[0].lowercase()
                                val rawVal = parts[1].removeSurrounding("\"").removeSurrounding("'")
                                val intVal = rawVal.toIntOrNull()
                                val floatVal = rawVal.toFloatOrNull()
                                when (k) {
                                    "rounding", "border_radius", "corner_radius" ->
                                        if (intVal != null) rounding = intVal.coerceIn(0, 20)
                                    "border_size", "border_width" ->
                                        if (intVal != null) borderSize = intVal.coerceIn(1, 3)
                                    "opacity", "active_opacity", "background_opacity", "background-opacity" ->
                                        if (floatVal != null) {
                                            val pct = if (floatVal <= 1.0f) (floatVal * 100f).toInt() else floatVal.toInt()
                                            opacityPercent = pct.coerceIn(20, 100)
                                        }
                                    "blur_size", "background_blur" ->
                                        if (intVal != null) blurDp = intVal.coerceIn(0, 24)
                                    "size" ->
                                        if (inBlurBlock && intVal != null) blurDp = intVal.coerceIn(0, 24)
                                    "enabled" ->
                                        if (inBlurBlock && rawVal.equals("false", ignoreCase = true)) blurDp = 0
                                }
                            }
                        }
                    }
                }
                return ParsedThemeExtras(rounding, borderSize, opacityPercent, blurDp)
            }

            fun scanExtraConfigs(dir: File): List<String> {
                val known =
                    listOf(
                        "light.mode",
                        "hyprland.conf",
                        "hyprlock.conf",
                        "waybar.css",
                        "btop.theme",
                        "neovim.lua",
                        "alacritty.toml",
                        "kitty.conf",
                        "ghostty.conf",
                        "icons.theme",
                        "shell.toml",
                    )
                return known.filter { dir.resolve(it).isFile }
            }

            suspend fun indexThemeFolder(dir: File, manifestFile: File) {
                runCatching {
                    val manifest =
                        runCatching { json.decodeFromString<ThemeManifest>(manifestFile.readText()) }
                            .getOrNull()
                            ?: parseFlexibleThemeManifest(dir, manifestFile)
                            ?: return
                    if (newLocalThemes.containsKey(manifest.id)) return
                    val backgrounds = scanBackgrounds(dir)
                    val extrasParsed = parseThemeGeometry(dir)
                    val extras = scanExtraConfigs(dir)
                    newLoadedThemes.add(
                        manifest.build(
                            backgrounds = backgrounds,
                            cornerRadiusDp = extrasParsed.rounding,
                            borderWidthDp = extrasParsed.borderSize,
                            extraConfigs = extras,
                            defaultOpacityPercent = extrasParsed.opacityPercent,
                            defaultBlurDp = extrasParsed.blurDp,
                        )
                    )

                    val cache = resolveCache(dir)
                    val size = cache.size ?: calcSize(dir).also { writeCache(dir, cache.copy(size = it)) }

                    newLocalThemes[manifest.id] =
                        LocalTheme(
                            manifest = manifest,
                            installPath = dir.absolutePath,
                            createdAt = cache.createdAt,
                            updatedAt = cache.updatedAt,
                            initSize = size,
                        )
                }
                    .onFailure { logError(it, "Failed to index local themes") }
            }

            searchRoots.filter { it.isDirectory }.forEach { root ->
                root.listFiles()?.forEach { entry ->
                    if (entry.isDirectory) {
                        val manifestFile =
                            entry.resolve("manifest.json").takeIf { it.isFile }
                                ?: entry.resolve("theme.json").takeIf { it.isFile }
                                ?: entry.resolve("colors.toml").takeIf { it.isFile }
                                ?: entry.resolve("alacritty.toml").takeIf { it.isFile }
                                ?: entry.resolve("kitty.conf").takeIf { it.isFile }
                                ?: entry.resolve("ghostty.conf").takeIf { it.isFile }
                        if (manifestFile != null) {
                            indexThemeFolder(entry, manifestFile)
                        }
                    } else if (entry.isFile && (entry.extension == "json" || entry.extension == "toml")) {
                        indexThemeFolder(root, entry)
                    }
                }
            }
            withContext(Dispatchers.Main) {
                localThemes.clear()
                localThemes.putAll(newLocalThemes)

                loadedThemes.clear()
                loadedThemes.addAll(builtInThemes)
                loadedThemes.addAll(newLoadedThemes)
            }
        }
    }

    @Deprecated("Migration from old theme format for backwards compatibility")
    @Suppress("DEPRECATION") // migration path used deprecated legacy theme APIs
    private suspend fun migrateOldThemes(themeDir: File) {
        // Legacy themes were stored as Java-serialized objects. Deserializing untrusted
        // bytes is an RCE vector (a crafted file dropped via the zip-slip in unzipTo, or any
        // path into themeDir, executes gadget chains on next launch). The old format is no
        // longer shipped. Instead of deserializing (RCE) or hard-deleting (data loss),
        // move them to a .legacy-backup/ subdir — inert bytes preserved, user can recover
        // if a future safe parser is added.
        val backupDir = themeDir.resolve(".legacy-backup")
        if (!backupDir.exists()) backupDir.mkdirs()
        themeDir.listFiles()?.forEach { file ->
            if (file.isFile) runCatching { file.renameTo(backupDir.resolve(file.name)) }
        }
    }

    private fun String.toColor(): Color {
        return try {
            Color(this.toColorInt())
        } catch (_: Exception) {
            toast("Invalid color: $this")
            Color.Unspecified
        }
    }

    fun ThemeManifest.build(
        backgrounds: List<String> = emptyList(),
        cornerRadiusDp: Int = 0,
        borderWidthDp: Int = 1,
        extraConfigs: List<String> = emptyList(),
        defaultOpacityPercent: Int? = null,
        defaultBlurDp: Int? = null,
    ): ThemeHolder {
        fun Map<String, String>.toProperties(): Properties {
            val props = Properties()
            for ((k, v) in this) props[k] = v
            return props
        }

        val lightTokenColors = light?.tokenColors.toTokenColorArray()
        val darkTokenColors = dark?.tokenColors.toTokenColorArray()

        return ThemeHolder(
            id = id,
            name = name,
            inheritBase = inheritBase,
            lightScheme = light?.build(isDarkTheme = false) ?: blueberry.lightScheme,
            darkScheme = dark?.build(isDarkTheme = true) ?: blueberry.darkScheme,
            lightTerminalColors = light?.terminalColors?.toProperties() ?: Properties(),
            darkTerminalColors = dark?.terminalColors?.toProperties() ?: Properties(),
            lightTokenColors = lightTokenColors,
            darkTokenColors = darkTokenColors,
            backgrounds = backgrounds,
            cornerRadiusDp = cornerRadiusDp,
            borderWidthDp = borderWidthDp,
            extraConfigs = extraConfigs,
            defaultOpacityPercent = defaultOpacityPercent,
            defaultBlurDp = defaultBlurDp,
        )
    }

    private fun KJsonElement?.toTokenColorArray(): JsonArray {
        if (this == null) return JsonArray()

        val gsonElement = JsonParser.parseString(this.toString())
        if (gsonElement.isJsonArray) return gsonElement.asJsonArray

        if (gsonElement.isJsonObject) {
            val convertedArray = JsonArray()
            for ((scope, colorHex) in gsonElement.asJsonObject.entrySet()) {
                val item =
                    JsonObject().apply {
                        addProperty("scope", scope)
                        val settings = JsonObject()
                        settings.addProperty("foreground", colorHex.asString)
                        add("settings", settings)
                    }
                convertedArray.add(item)
            }
            return convertedArray
        }

        return JsonArray()
    }

    fun ThemePaletteNew.build(isDarkTheme: Boolean): ColorScheme {
        return if (isDarkTheme) {
            darkColorScheme(
                primary = baseColors?.primary?.toColor() ?: blueberry.darkScheme.primary,
                onPrimary = baseColors?.onPrimary?.toColor() ?: blueberry.darkScheme.onPrimary,
                primaryContainer = baseColors?.primaryContainer?.toColor() ?: blueberry.darkScheme.primaryContainer,
                onPrimaryContainer =
                    baseColors?.onPrimaryContainer?.toColor() ?: blueberry.darkScheme.onPrimaryContainer,
                secondary = baseColors?.secondary?.toColor() ?: blueberry.darkScheme.secondary,
                onSecondary = baseColors?.onSecondary?.toColor() ?: blueberry.darkScheme.onSecondary,
                secondaryContainer =
                    baseColors?.secondaryContainer?.toColor() ?: blueberry.darkScheme.secondaryContainer,
                onSecondaryContainer =
                    baseColors?.onSecondaryContainer?.toColor() ?: blueberry.darkScheme.onSecondaryContainer,
                tertiary = baseColors?.tertiary?.toColor() ?: blueberry.darkScheme.tertiary,
                onTertiary = baseColors?.onTertiary?.toColor() ?: blueberry.darkScheme.onTertiary,
                tertiaryContainer = baseColors?.tertiaryContainer?.toColor() ?: blueberry.darkScheme.tertiaryContainer,
                onTertiaryContainer =
                    baseColors?.onTertiaryContainer?.toColor() ?: blueberry.darkScheme.onTertiaryContainer,
                error = baseColors?.error?.toColor() ?: blueberry.darkScheme.error,
                onError = baseColors?.onError?.toColor() ?: blueberry.darkScheme.onError,
                errorContainer = baseColors?.errorContainer?.toColor() ?: blueberry.darkScheme.errorContainer,
                onErrorContainer = baseColors?.onErrorContainer?.toColor() ?: blueberry.darkScheme.onErrorContainer,
                background = baseColors?.background?.toColor() ?: blueberry.darkScheme.background,
                onBackground = baseColors?.onBackground?.toColor() ?: blueberry.darkScheme.onBackground,
                surface = baseColors?.surface?.toColor() ?: blueberry.darkScheme.surface,
                onSurface = baseColors?.onSurface?.toColor() ?: blueberry.darkScheme.onSurface,
                surfaceVariant = baseColors?.surfaceVariant?.toColor() ?: blueberry.darkScheme.surfaceVariant,
                onSurfaceVariant = baseColors?.onSurfaceVariant?.toColor() ?: blueberry.darkScheme.onSurfaceVariant,
                outline = baseColors?.outline?.toColor() ?: blueberry.darkScheme.outline,
                outlineVariant = baseColors?.outlineVariant?.toColor() ?: blueberry.darkScheme.outlineVariant,
                scrim = baseColors?.scrim?.toColor() ?: blueberry.darkScheme.scrim,
                inverseSurface = baseColors?.inverseSurface?.toColor() ?: blueberry.darkScheme.inverseSurface,
                inverseOnSurface = baseColors?.inverseOnSurface?.toColor() ?: blueberry.darkScheme.inverseOnSurface,
                inversePrimary = baseColors?.inversePrimary?.toColor() ?: blueberry.darkScheme.inversePrimary,
                surfaceTint = baseColors?.surfaceTint?.toColor() ?: blueberry.darkScheme.surfaceTint,
                surfaceDim = baseColors?.surfaceDim?.toColor() ?: blueberry.darkScheme.surfaceDim,
                surfaceBright = baseColors?.surfaceBright?.toColor() ?: blueberry.darkScheme.surfaceBright,
                surfaceContainerLowest =
                    baseColors?.surfaceContainerLowest?.toColor() ?: blueberry.darkScheme.surfaceContainerLowest,
                surfaceContainerLow =
                    baseColors?.surfaceContainerLow?.toColor() ?: blueberry.darkScheme.surfaceContainerLow,
                surfaceContainer = baseColors?.surfaceContainer?.toColor() ?: blueberry.darkScheme.surfaceContainer,
                surfaceContainerHigh =
                    baseColors?.surfaceContainerHigh?.toColor() ?: blueberry.darkScheme.surfaceContainerHigh,
                surfaceContainerHighest =
                    baseColors?.surfaceContainerHighest?.toColor() ?: blueberry.darkScheme.surfaceContainerHighest,
            )
        } else {
            lightColorScheme(
                primary = baseColors?.primary?.toColor() ?: blueberry.lightScheme.primary,
                onPrimary = baseColors?.onPrimary?.toColor() ?: blueberry.lightScheme.onPrimary,
                primaryContainer = baseColors?.primaryContainer?.toColor() ?: blueberry.lightScheme.primaryContainer,
                onPrimaryContainer =
                    baseColors?.onPrimaryContainer?.toColor() ?: blueberry.lightScheme.onPrimaryContainer,
                secondary = baseColors?.secondary?.toColor() ?: blueberry.lightScheme.secondary,
                onSecondary = baseColors?.onSecondary?.toColor() ?: blueberry.lightScheme.onSecondary,
                secondaryContainer =
                    baseColors?.secondaryContainer?.toColor() ?: blueberry.lightScheme.secondaryContainer,
                onSecondaryContainer =
                    baseColors?.onSecondaryContainer?.toColor() ?: blueberry.lightScheme.onSecondaryContainer,
                tertiary = baseColors?.tertiary?.toColor() ?: blueberry.lightScheme.tertiary,
                onTertiary = baseColors?.onTertiary?.toColor() ?: blueberry.lightScheme.onTertiary,
                tertiaryContainer = baseColors?.tertiaryContainer?.toColor() ?: blueberry.lightScheme.tertiaryContainer,
                onTertiaryContainer =
                    baseColors?.onTertiaryContainer?.toColor() ?: blueberry.lightScheme.onTertiaryContainer,
                error = baseColors?.error?.toColor() ?: blueberry.lightScheme.error,
                onError = baseColors?.onError?.toColor() ?: blueberry.lightScheme.onError,
                errorContainer = baseColors?.errorContainer?.toColor() ?: blueberry.lightScheme.errorContainer,
                onErrorContainer = baseColors?.onErrorContainer?.toColor() ?: blueberry.lightScheme.onErrorContainer,
                background = baseColors?.background?.toColor() ?: blueberry.lightScheme.background,
                onBackground = baseColors?.onBackground?.toColor() ?: blueberry.lightScheme.onBackground,
                surface = baseColors?.surface?.toColor() ?: blueberry.lightScheme.surface,
                onSurface = baseColors?.onSurface?.toColor() ?: blueberry.lightScheme.onSurface,
                surfaceVariant = baseColors?.surfaceVariant?.toColor() ?: blueberry.lightScheme.surfaceVariant,
                onSurfaceVariant = baseColors?.onSurfaceVariant?.toColor() ?: blueberry.lightScheme.onSurfaceVariant,
                outline = baseColors?.outline?.toColor() ?: blueberry.lightScheme.outline,
                outlineVariant = baseColors?.outlineVariant?.toColor() ?: blueberry.lightScheme.outlineVariant,
                scrim = baseColors?.scrim?.toColor() ?: blueberry.lightScheme.scrim,
                inverseSurface = baseColors?.inverseSurface?.toColor() ?: blueberry.lightScheme.inverseSurface,
                inverseOnSurface = baseColors?.inverseOnSurface?.toColor() ?: blueberry.lightScheme.inverseOnSurface,
                inversePrimary = baseColors?.inversePrimary?.toColor() ?: blueberry.lightScheme.inversePrimary,
                surfaceTint = baseColors?.surfaceTint?.toColor() ?: blueberry.lightScheme.surfaceTint,
                surfaceDim = baseColors?.surfaceDim?.toColor() ?: blueberry.lightScheme.surfaceDim,
                surfaceBright = baseColors?.surfaceBright?.toColor() ?: blueberry.lightScheme.surfaceBright,
                surfaceContainerLowest =
                    baseColors?.surfaceContainerLowest?.toColor() ?: blueberry.lightScheme.surfaceContainerLowest,
                surfaceContainerLow =
                    baseColors?.surfaceContainerLow?.toColor() ?: blueberry.lightScheme.surfaceContainerLow,
                surfaceContainer = baseColors?.surfaceContainer?.toColor() ?: blueberry.lightScheme.surfaceContainer,
                surfaceContainerHigh =
                    baseColors?.surfaceContainerHigh?.toColor() ?: blueberry.lightScheme.surfaceContainerHigh,
                surfaceContainerHighest =
                    baseColors?.surfaceContainerHighest?.toColor() ?: blueberry.lightScheme.surfaceContainerHighest,
            )
        }
    }
}
