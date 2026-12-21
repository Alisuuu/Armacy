package com.rk.terminal

import androidx.compose.runtime.mutableStateListOf
import com.rk.file.sandboxHomeDir
import com.rk.settings.Preference
import java.io.File

enum class ProjectType(val label: String, val badgeColorHex: Long) {
    ANDROID_GRADLE("Android / Gradle", 0xFF8A99FF),
    NODE_JS("Node.js", 0xFF3DDC84),
    PYTHON("Python", 0xFFFFD54F),
    GIT_REPO("Git Repo", 0xFFB084FF),
    GENERAL("Projeto", 0xFF9E9E9E),
}

data class ProjectItem(
    val name: String,
    val path: String,
    val type: ProjectType,
    val lastModified: Long = 0L,
    val gitBranch: String? = null,
    /** true quando o usuario adicionou a pasta manualmente (renomeavel/removivel). */
    val userAdded: Boolean = false,
)

/**
 * Lista de projetos do workspace:
 * - [userProjects]: pastas que o usuario adicionou com um nome escolhido por ele (persistidas em SharedPreferences -
 *   sobrevivem ao reinicio do app).
 * - descoberta automatica ([scanProjects]) nas raizes conhecidas.
 *
 * [projectList] e a juncao das duas (as do usuario primeiro), deduplicada por caminho.
 */
object ProjectsManager {
    private const val USER_PROJECTS_KEY = "azterm_user_projects"
    private const val SEP = "|"

    val projectList = mutableStateListOf<ProjectItem>()
    val userProjects = mutableStateListOf<ProjectItem>()

    private val scanned = mutableListOf<ProjectItem>()
    private var loaded = false

    fun detectProjectType(dir: File): ProjectType {
        return when {
            File(dir, "build.gradle.kts").exists() ||
                File(dir, "build.gradle").exists() ||
                File(dir, "settings.gradle.kts").exists() -> ProjectType.ANDROID_GRADLE
            File(dir, "package.json").exists() -> ProjectType.NODE_JS
            File(dir, "requirements.txt").exists() ||
                File(dir, "pyproject.toml").exists() ||
                File(dir, "main.py").exists() -> ProjectType.PYTHON
            File(dir, ".git").exists() -> ProjectType.GIT_REPO
            else -> ProjectType.GENERAL
        }
    }

    fun isAndroidProject(dir: File): Boolean {
        if (!dir.isDirectory) return false
        return File(dir, "gradlew").exists() ||
            File(dir, "build.gradle.kts").exists() ||
            File(dir, "build.gradle").exists() ||
            File(dir, "settings.gradle.kts").exists() ||
            File(dir, "settings.gradle").exists()
    }

    private fun makeItem(path: String, name: String, userAdded: Boolean): ProjectItem {
        val dir = File(path)
        return ProjectItem(
            name = name.trim().ifBlank { dir.name.ifBlank { "Projeto" } },
            path = dir.absolutePath,
            type = detectProjectType(dir),
            lastModified = dir.lastModified(),
            gitBranch = WorkspaceState.detectGitBranch(dir.absolutePath),
            userAdded = userAdded,
        )
    }

    /** Le (uma unica vez) os projetos adicionados pelo usuario. Idempotente. */
    fun ensureLoaded() {
        if (loaded) return
        loaded = true
        val raw = runCatching { Preference.getString(USER_PROJECTS_KEY, "") }.getOrDefault("")
        raw.lineSequence().forEach { line ->
            if (!line.contains(SEP)) return@forEach
            val name = line.substringBeforeLast(SEP).trim()
            val path = line.substringAfterLast(SEP).trim()
            if (path.isBlank()) return@forEach
            if (!File(path).isDirectory) return@forEach
            userProjects.add(makeItem(path, name, userAdded = true))
        }
    }

    private fun persistUserProjects() {
        val payload = userProjects.joinToString("\n") { "${it.name}$SEP${it.path}" }
        runCatching { Preference.setString(USER_PROJECTS_KEY, payload) }
    }

    /** Nome exibido para o projeto ativo: prefere o nome dado pelo usuario. */
    fun displayNameFor(path: String): String? {
        ensureLoaded()
        return userProjects.firstOrNull { it.path == path }?.name
    }

    /** Adiciona uma pasta como projeto com o nome escolhido pelo usuario. Retorna null se a pasta nao existir. */
    fun addProject(path: String, name: String): ProjectItem? {
        ensureLoaded()
        val dir = File(path.trim())
        if (!dir.isDirectory) return null
        val item = makeItem(dir.absolutePath, name, userAdded = true)
        userProjects.removeAll { it.path == item.path }
        userProjects.add(0, item)
        persistUserProjects()
        refreshList()
        return item
    }

    fun renameProject(path: String, newName: String) {
        ensureLoaded()
        val index = userProjects.indexOfFirst { it.path == path }
        if (index < 0) return
        val old = userProjects[index]
        val updated = old.copy(name = newName.trim().ifBlank { old.name })
        userProjects[index] = updated
        persistUserProjects()
        refreshList()
    }

    fun removeProject(path: String) {
        ensureLoaded()
        userProjects.removeAll { it.path == path }
        persistUserProjects()
        refreshList()
    }

    fun isUserProject(path: String): Boolean {
        ensureLoaded()
        return userProjects.any { it.path == path }
    }

    /** Remescla usuario + escaneados sem ler o disco (usado ao adicionar/renomear/remover). */
    fun refreshList(): List<ProjectItem> {
        ensureLoaded()
        val merged = LinkedHashMap<String, ProjectItem>()
        userProjects.forEach { merged[it.path] = it }
        scanned.forEach { merged.putIfAbsent(it.path, it) }

        val activePath = WorkspaceState.activeProjectDir
        if (activePath.isNotBlank() && !merged.containsKey(activePath)) {
            val activeDir = File(activePath)
            if (activeDir.exists()) {
                merged[activePath] = makeItem(activePath, activeDir.name, userAdded = false)
            }
        }

        val distinct = merged.values.toList()
        projectList.clear()
        projectList.addAll(distinct)
        return distinct
    }

    fun scanProjects(): List<ProjectItem> {
        ensureLoaded()
        val found = mutableListOf<ProjectItem>()
        val searchRoots =
            listOf(
                File("/sdcard/Download/dev"),
                File("/sdcard/Download"),
                File("/sdcard/Projects"),
                sandboxHomeDir(),
            )

        for (root in searchRoots) {
            if (root.exists() && root.isDirectory) {
                // Se o root em si for um projeto
                val rootType = detectProjectType(root)
                if (rootType != ProjectType.GENERAL) {
                    found.add(
                        ProjectItem(
                            name = root.name,
                            path = root.absolutePath,
                            type = rootType,
                            lastModified = root.lastModified(),
                            gitBranch = WorkspaceState.detectGitBranch(root.absolutePath),
                        )
                    )
                }

                // Subdiretorios diretos
                root
                    .listFiles()
                    ?.filter { it.isDirectory && !it.name.startsWith(".") }
                    ?.forEach { sub ->
                        val type = detectProjectType(sub)
                        val hasSubProject = File(sub, "projeto").exists()
                        if (type != ProjectType.GENERAL || hasSubProject) {
                            val finalPath = if (hasSubProject) File(sub, "projeto").absolutePath else sub.absolutePath
                            val finalName = if (hasSubProject) "${sub.name}/projeto" else sub.name
                            found.add(
                                ProjectItem(
                                    name = finalName,
                                    path = finalPath,
                                    type = detectProjectType(File(finalPath)),
                                    lastModified = sub.lastModified(),
                                    gitBranch = WorkspaceState.detectGitBranch(finalPath),
                                )
                            )
                        }
                    }
            }
        }

        scanned.clear()
        scanned.addAll(found.distinctBy { it.path })
        return refreshList()
    }
}
