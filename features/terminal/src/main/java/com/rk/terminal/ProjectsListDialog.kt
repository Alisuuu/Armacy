package com.rk.terminal

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rk.activities.terminal.Terminal
import com.rk.file.sandboxHomeDir
import com.rk.resources.drawables
import com.rk.resources.strings
import com.rk.theme.OmarchyTokens
import java.io.File
import kotlinx.coroutines.launch

@Composable
fun ProjectsListDialog(
    terminalActivity: Terminal,
    context: Context,
    onDismissRequest: () -> Unit,
    onSelectProject: (ProjectItem) -> Unit,
) {
    var searchQuery by remember { mutableStateOf("") }
    var showAddDialog by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<ProjectItem?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        ProjectsManager.ensureLoaded()
        if (ProjectsManager.projectList.isEmpty()) {
            ProjectsManager.scanProjects()
        }
    }

    val filteredProjects =
        remember(searchQuery, ProjectsManager.projectList.size) {
            if (searchQuery.isBlank()) {
                ProjectsManager.projectList.toList()
            } else {
                ProjectsManager.projectList.filter {
                    it.name.contains(searchQuery, ignoreCase = true) || it.path.contains(searchQuery, ignoreCase = true)
                }
            }
        }
    val userItems = filteredProjects.filter { it.userAdded }
    val foundItems = filteredProjects.filter { !it.userAdded }

    AlertDialog(
        onDismissRequest = onDismissRequest,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        painter = painterResource(drawables.folder),
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(strings.omarchy_projects_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                }
                IconButton(onClick = onDismissRequest, modifier = Modifier.size(28.dp)) {
                    Icon(imageVector = Icons.Default.Close, contentDescription = stringResource(strings.omarchy_close))
                }
            }
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Campo de busca
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text(stringResource(strings.omarchy_filter_projects_hint), fontSize = 12.sp) },
                    singleLine = true,
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    },
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                )

                Spacer(modifier = Modifier.height(10.dp))

                if (filteredProjects.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxWidth().height(120.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(strings.omarchy_no_projects_yet),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().heightIn(max = 340.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (userItems.isNotEmpty()) {
                            item(key = "header-user") { ProjectsSectionHeader(stringResource(strings.omarchy_your_projects)) }
                            items(userItems, key = { it.path }) { item ->
                                ProjectRow(
                                    item = item,
                                    isActive = item.path == WorkspaceState.activeProjectDir,
                                    onSelect = {
                                        onSelectProject(item)
                                        onDismissRequest()
                                    },
                                    onRename = { renameTarget = item },
                                    onRemove = {
                                        ProjectsManager.removeProject(item.path)
                                        Toast.makeText(
                                                context,
                                                "\"${item.name}\" removido da lista",
                                                Toast.LENGTH_SHORT,
                                            )
                                            .show()
                                    },
                                )
                            }
                        }

                        if (foundItems.isNotEmpty()) {
                            item(key = "header-found") { ProjectsSectionHeader("Detectados automaticamente") }
                            items(foundItems, key = { it.path }) { item ->
                                ProjectRow(
                                    item = item,
                                    isActive = item.path == WorkspaceState.activeProjectDir,
                                    onSelect = {
                                        onSelectProject(item)
                                        onDismissRequest()
                                    },
                                    onRename = null,
                                    onRemove = null,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        scope.launch {
                            val count = ProjectsManager.scanProjects().size
                            Toast.makeText(context, "$count projetos encontrados", Toast.LENGTH_SHORT).show()
                        }
                    },
                    shape = RoundedCornerShape(0.dp),
                ) {
                    Text("Escanear", fontSize = 11.5.sp)
                }

                Button(
                    onClick = {
                        hideSoftKeyboard(context)
                        showAddDialog = true
                    },
                    shape = RoundedCornerShape(0.dp),
                ) {
                    Icon(imageVector = Icons.Default.Add, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("+ Adicionar", fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = {
                    hideSoftKeyboard(context)
                    onDismissRequest()
                }
            ) {
                Text("Fechar")
            }
        },
    )

    if (showAddDialog) {
        AddProjectDialog(
            context = context,
            initialPath = terminalActivity.explorerPath.ifBlank { WorkspaceState.activeProjectDir },
            onDismiss = { showAddDialog = false },
            onAdd = { name, path ->
                val item = ProjectsManager.addProject(path, name)
                if (item != null) {
                    WorkspaceState.updateProjectContext(item.path)
                    terminalActivity.explorerPath = item.path
                    Toast.makeText(context, "✔ Projeto \"${item.name}\" adicionado", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(context, "Pasta não encontrada: $path", Toast.LENGTH_SHORT).show()
                }
            },
        )
    }

    renameTarget?.let { target ->
        RenameProjectDialog(
            project = target,
            onDismiss = { renameTarget = null },
            onConfirm = { newName ->
                ProjectsManager.renameProject(target.path, newName)
                Toast.makeText(context, "Projeto renomeado para \"$newName\"", Toast.LENGTH_SHORT).show()
            },
        )
    }
}

/**
 * Dialogo para adicionar uma pasta como projeto, com nome personalizado. Usado pela lista de projetos e pela tela
 * inicial.
 */
@Composable
fun AddProjectDialog(
    context: Context,
    initialPath: String,
    onDismiss: () -> Unit,
    onAdd: (name: String, path: String) -> Unit,
) {
    var path by remember { mutableStateOf(initialPath.trim()) }
    var name by remember { mutableStateOf(File(initialPath.trim()).name) }
    var nameTouched by remember { mutableStateOf(false) }
    var showPicker by remember { mutableStateOf(false) }

    val trimmedPath = path.trim()
    val dirExists = trimmedPath.isNotBlank() && File(trimmedPath).isDirectory

    AlertDialog(
        onDismissRequest = {
            hideSoftKeyboard(context)
            onDismiss()
        },
        shape = OmarchyTokens.DialogShape,
        containerColor = OmarchyTokens.WindowBg,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
        title = {
            Text(
                "// adicionar projeto",
                fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                color = OmarchyTokens.Blue,
            )
        },
        text = {
            // Rolável: com o teclado aberto o campo de nome continua alcançável.
            Column(
                modifier = Modifier.fillMaxWidth().heightIn(max = 340.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // Nome primeiro: é o campo principal e não pode ficar coberto
                // pelo teclado quando o usuário toca nele.
                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it
                        nameTouched = true
                    },
                    label = { Text(stringResource(strings.omarchy_project_name_label)) },
                    placeholder = { Text(stringResource(strings.omarchy_project_name_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                OutlinedTextField(
                    value = path,
                    onValueChange = {
                        path = it
                        if (!nameTouched) {
                            name = File(it.trim()).name
                        }
                    },
                    label = { Text("Pasta (caminho)") },
                    singleLine = true,
                    isError = trimmedPath.isNotBlank() && !dirExists,
                    supportingText = {
                        if (trimmedPath.isNotBlank() && !dirExists) {
                            Text("Pasta não encontrada", color = MaterialTheme.colorScheme.error)
                        } else {
                            Text("Toque na pasta para navegar e escolher")
                        }
                    },
                    trailingIcon = {
                        IconButton(
                            onClick = {
                                hideSoftKeyboard(context)
                                showPicker = true
                            }
                        ) {
                            Icon(
                                painter = painterResource(drawables.folder),
                                contentDescription = "Selecionar pasta",
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )

                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    SuggestionChip(onClick = { path = "/sdcard" }, label = { Text("sdcard", fontSize = 11.sp) })
                    SuggestionChip(
                        onClick = { path = "/sdcard/Download" },
                        label = { Text("Download", fontSize = 11.sp) },
                    )
                    SuggestionChip(
                        onClick = { path = "/sdcard/Download/dev" },
                        label = { Text("dev", fontSize = 11.sp) },
                    )
                    SuggestionChip(
                        onClick = { path = sandboxHomeDir().absolutePath },
                        label = { Text("Home", fontSize = 11.sp) },
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = dirExists,
                onClick = {
                    hideSoftKeyboard(context)
                    onAdd(name.trim().ifBlank { File(trimmedPath).name }, trimmedPath)
                    onDismiss()
                },
            ) {
                Text("Adicionar", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(
                onClick = {
                    hideSoftKeyboard(context)
                    onDismiss()
                }
            ) {
                Text("Cancelar")
            }
        },
    )

    if (showPicker) {
        FolderPickerDialog(
            context = context,
            initialPath = trimmedPath.ifBlank { initialPath },
            onDismiss = { showPicker = false },
            onSelect = { selected ->
                path = selected
                if (!nameTouched) {
                    name = File(selected).name
                }
                showPicker = false
            },
        )
    }
}

/**
 * Navegador de pastas: entra nas subpastas e permite escolher a atual (ou a própria subpasta) como projeto — sem
 * precisar digitar o caminho.
 */
@Composable
fun FolderPickerDialog(
    context: Context,
    initialPath: String,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit,
) {
    val start = if (initialPath.isNotBlank() && File(initialPath).isDirectory) initialPath else "/sdcard"
    var currentPath by remember { mutableStateOf(start) }

    val dirs =
        remember(currentPath) {
            val dir = File(currentPath)
            runCatching {
                    dir.listFiles()
                        ?.filter { it.isDirectory }
                        ?.sortedWith(compareBy({ it.name.startsWith(".") }, { it.name.lowercase() })) ?: emptyList()
                }
                .getOrDefault(emptyList())
        }
    val parent = File(currentPath).parentFile

    AlertDialog(
        onDismissRequest = {
            hideSoftKeyboard(context)
            onDismiss()
        },
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
        title = {
            Column {
                Text("Selecionar pasta", fontWeight = FontWeight.Bold)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { if (parent != null) currentPath = parent.absolutePath },
                        enabled = parent != null,
                        modifier = Modifier.size(26.dp),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(strings.omarchy_up_folder),
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = currentPath,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    SuggestionChip(onClick = { currentPath = "/sdcard" }, label = { Text("sdcard", fontSize = 11.sp) })
                    SuggestionChip(
                        onClick = { currentPath = "/sdcard/Download" },
                        label = { Text("Download", fontSize = 11.sp) },
                    )
                    SuggestionChip(
                        onClick = { currentPath = "/sdcard/Download/dev" },
                        label = { Text("dev", fontSize = 11.sp) },
                    )
                    SuggestionChip(
                        onClick = { currentPath = sandboxHomeDir().absolutePath },
                        label = { Text("Home", fontSize = 11.sp) },
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                if (dirs.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxWidth().height(90.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "Nenhuma subpasta aqui",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().heightIn(max = 300.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        items(dirs, key = { it.absolutePath }) { sub ->
                            Surface(
                                shape = RoundedCornerShape(0.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                modifier = Modifier.fillMaxWidth().clickable { currentPath = sub.absolutePath },
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        painter = painterResource(drawables.folder),
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = sub.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    IconButton(
                                        onClick = { onSelect(sub.absolutePath) },
                                        modifier = Modifier.size(28.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Check,
                                            contentDescription = "Escolher ${sub.name}",
                                            modifier = Modifier.size(16.dp),
                                            tint = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSelect(currentPath) }) {
                Text("Selecionar esta pasta", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(
                onClick = {
                    hideSoftKeyboard(context)
                    onDismiss()
                }
            ) {
                Text("Cancelar")
            }
        },
    )
}

@Composable
private fun RenameProjectDialog(
    project: ProjectItem,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var value by remember { mutableStateOf(project.name) }
    val context = LocalContext.current

    AlertDialog(
        onDismissRequest = {
            hideSoftKeyboard(context)
            onDismiss()
        },
        title = { Text("Renomear projeto", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = project.path,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it },
                    label = { Text(stringResource(strings.omarchy_project_name_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = value.trim().isNotBlank(),
                onClick = {
                    hideSoftKeyboard(context)
                    onConfirm(value.trim())
                    onDismiss()
                },
            ) {
                Text(stringResource(strings.omarchy_save_btn))
            }
        },
        dismissButton = {
            TextButton(
                onClick = {
                    hideSoftKeyboard(context)
                    onDismiss()
                }
            ) {
                Text("Cancelar")
            }
        },
    )
}

@Composable
private fun ProjectsSectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 2.dp),
    )
}

@Composable
private fun ProjectRow(
    item: ProjectItem,
    isActive: Boolean,
    onSelect: () -> Unit,
    onRename: (() -> Unit)?,
    onRemove: (() -> Unit)?,
) {
    Surface(
        shape = RoundedCornerShape(0.dp),
        color =
            if (isActive) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
            else MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onSelect),
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Ícone de status
            Box(
                modifier =
                    Modifier.size(8.dp)
                        .clip(CircleShape)
                        .background(if (isActive) Color(0xFF3DDC84) else Color(item.type.badgeColorHex))
            )

            Spacer(modifier = Modifier.width(10.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = item.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Surface(
                        shape = RoundedCornerShape(0.dp),
                        color = Color(item.type.badgeColorHex).copy(alpha = 0.2f),
                    ) {
                        Text(
                            text = item.type.label,
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(item.type.badgeColorHex),
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                        )
                    }
                }
                Text(
                    text = item.path,
                    style = MaterialTheme.typography.bodySmall,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (isActive) {
                Text(
                    text = "Ativo",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF3DDC84),
                    modifier = Modifier.padding(start = 6.dp),
                )
            }

            if (onRename != null) {
                IconButton(onClick = onRename, modifier = Modifier.size(28.dp)) {
                    Icon(
                        imageVector = Icons.Outlined.Edit,
                        contentDescription = "Renomear projeto",
                        modifier = Modifier.size(15.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (onRemove != null) {
                IconButton(onClick = onRemove, modifier = Modifier.size(28.dp)) {
                    Icon(
                        imageVector = Icons.Outlined.Delete,
                        contentDescription = stringResource(strings.omarchy_remove_from_list),
                        modifier = Modifier.size(15.dp),
                        tint = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
    }
}
