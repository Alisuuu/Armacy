package com.rk.terminal

import android.content.Context
import android.widget.Toast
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.rk.resources.getString
import com.rk.resources.strings
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rk.exec.awaitExit
import com.rk.exec.readStdout
import com.rk.exec.ubuntuProcess
import com.rk.theme.OmarchyTokens
import com.rk.theme.TuiProgressBar
import kotlinx.coroutines.launch

/** Pacote instalado no rootfs Ubuntu (proot). */
data class LinuxPackage(val name: String, val version: String)

/**
 * Lista e desinstala programas do Linux (rootfs Ubuntu do proot).
 *
 * A lista vem de `dpkg -l` (o mesmo banco que o `apt` usa), então pacotes como `nodejs`, `python3`, `git` aparecem aqui
 * e podem ser removidos com `apt-get remove --purge` — rodado dentro do container, com simulação antes para o usuário
 * ver o que seria afetado.
 */
@Composable
fun PackagesDialog(
    context: Context,
    onDismissRequest: () -> Unit,
) {
    var packages by remember { mutableStateOf<List<LinuxPackage>?>(null) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    var refreshTick by remember { mutableIntStateOf(0) }
    var target by remember { mutableStateOf<LinuxPackage?>(null) }

    LaunchedEffect(refreshTick) {
        loadError = null
        packages = null
        val result = runCatching { listLinuxPackages() }
        result.onSuccess { packages = it }
        result.onFailure {
            packages = emptyList()
            loadError = it.message ?: "Não foi possível ler os pacotes do Linux"
        }
    }

    val filtered =
        remember(packages, query) {
            val all = packages ?: emptyList()
            if (query.isBlank()) all else all.filter { it.name.contains(query.trim(), ignoreCase = true) }
        }

    AlertDialog(
        shape = OmarchyTokens.DialogShape,
        containerColor = OmarchyTokens.WindowBg,
        titleContentColor = OmarchyTokens.TextPrimary,
        textContentColor = OmarchyTokens.TextSecondary,
        onDismissRequest = {
            hideSoftKeyboard(context)
            onDismissRequest()
        },
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Text("Programas instalados", fontWeight = FontWeight.Bold)
                    Text(
                        text =
                            when {
                                packages == null -> stringResource(strings.omarchy_reading_linux)
                                loadError != null -> stringResource(strings.omarchy_read_error)
                                else -> stringResource(strings.omarchy_packages_count, packages!!.size)
                            },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(
                    onClick = {
                        hideSoftKeyboard(context)
                        onDismissRequest()
                    },
                    modifier = Modifier.size(28.dp),
                ) {
                    Icon(imageVector = Icons.Default.Close, contentDescription = stringResource(strings.omarchy_close))
                }
            }
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text(stringResource(strings.omarchy_filter_by_name_hint), fontSize = 12.sp) },
                    singleLine = true,
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }, modifier = Modifier.size(24.dp)) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = stringResource(strings.omarchy_clear_filter),
                                    modifier = Modifier.size(14.dp),
                                )
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                )

                when {
                    packages == null -> {
                        Column(
                            modifier = Modifier.fillMaxWidth().heightIn(max = 260.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            TuiProgressBar(widthChars = 16, color = OmarchyTokens.Cyan, showPercent = false)
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = "Lendo pacotes instalados…",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    loadError != null -> {
                        Column(modifier = Modifier.fillMaxWidth().heightIn(max = 200.dp)) {
                            Text(
                                text = loadError!!,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "Abra a aba Terminal e rode `dpkg -l` para conferir manualmente.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    filtered.isEmpty() -> {
                        Box(
                            modifier = Modifier.fillMaxWidth().heightIn(max = 160.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text =
                                    if (packages!!.isEmpty()) "Nenhum pacote encontrado no Linux."
                                    else "Nenhum pacote com \"$query\".",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    else -> {
                        LazyColumn(
                            modifier = Modifier.fillMaxWidth().heightIn(max = 340.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            items(filtered, key = { it.name }) { pkg ->
                                PackageRow(
                                    pkg = pkg,
                                    onRemove = { target = pkg },
                                )
                            }
                        }
                    }
                }

                if (loadError == null && packages != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(strings.omarchy_tap_trash_uninstall),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        TextButton(onClick = { refreshTick++ }) { Text(stringResource(strings.omarchy_refresh_btn), fontSize = 11.5.sp) }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    hideSoftKeyboard(context)
                    onDismissRequest()
                }
            ) {
                Text(stringResource(strings.omarchy_close), fontWeight = FontWeight.Bold)
            }
        },
    )

    target?.let { pkg ->
        RemovePackageDialog(
            pkg = pkg,
            context = context,
            onDismiss = { target = null },
            onFinished = { ok, message ->
                target = null
                Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                if (ok) refreshTick++
            },
        )
    }
}

@Composable
private fun PackageRow(
    pkg: LinuxPackage,
    onRemove: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(0.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = pkg.name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = pkg.version,
                    style = MaterialTheme.typography.bodySmall,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = onRemove, modifier = Modifier.size(30.dp)) {
                Icon(
                    imageVector = Icons.Outlined.Delete,
                    contentDescription = "Desinstalar ${pkg.name}",
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

/**
 * Confirmação de desinstalação: primeiro simula (`apt-get -s`) para mostrar tudo que sairia junto, e só então executa
 * de verdade.
 */
@Composable
private fun RemovePackageDialog(
    pkg: LinuxPackage,
    context: Context,
    onDismiss: () -> Unit,
    onFinished: (ok: Boolean, message: String) -> Unit,
) {
    var affected by remember { mutableStateOf<List<String>?>(null) }
    var removing by remember { mutableStateOf(false) }
    var simulateError by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(pkg.name) {
        val result = runCatching { simulateRemoval(pkg.name) }
        result.onSuccess { affected = it }
        result.onFailure {
            affected = emptyList()
            simulateError = it.message ?: strings.omarchy_cannot_simulate_remove.getString()
        }
    }

    AlertDialog(
        shape = OmarchyTokens.DialogShape,
        containerColor = OmarchyTokens.WindowBg,
        titleContentColor = OmarchyTokens.TextPrimary,
        textContentColor = OmarchyTokens.TextSecondary,
        onDismissRequest = { if (!removing) onDismiss() },
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
        title = { Text(stringResource(strings.omarchy_uninstall_pkg_q, pkg.name), fontWeight = FontWeight.Bold) },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "Versão: ${pkg.version}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(10.dp))

                when {
                    affected == null -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TuiProgressBar(widthChars = 10, color = OmarchyTokens.Cyan, showPercent = false, fontSize = 10.sp)
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = "Verificando o que será removido…",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }

                    simulateError != null -> {
                        Text(
                            text = simulateError!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }

                    affected!!.isEmpty() -> {
                        Text(
                            text = "Nada a remover: o pacote já não está instalado.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }

                    else -> {
                        Text(
                            text = "Serão removidos ${affected!!.size} pacotes (o sistema pode depender deles):",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Bold,
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 200.dp)) {
                            items(affected!!, key = { it }) { name ->
                                Text(
                                    text = "• $name",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontSize = 12.sp,
                                    color =
                                        if (name == pkg.name) {
                                            MaterialTheme.colorScheme.error
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(vertical = 1.dp),
                                )
                            }
                        }
                    }
                }

                if (removing) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TuiProgressBar(widthChars = 14, color = OmarchyTokens.Yellow, showPercent = false, fontSize = 10.sp)
                        Spacer(modifier = Modifier.width(10.dp))
                        Text("Removendo…", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = affected != null && !removing,
                onClick = {
                    removing = true
                    scope.launch {
                        val result = runCatching { removePackage(pkg.name) }
                        result.fold(
                            onSuccess = { out ->
                                val ok = out.code == 0
                                val tail =
                                    out.output
                                        .lineSequence()
                                        .map { it.trim() }
                                        .filter { it.isNotEmpty() }
                                        .toList()
                                        .takeLast(3)
                                        .joinToString(" / ")
                                onFinished(
                                    ok,
                                    if (ok) "✔ ${pkg.name} desinstalado"
                                    else "Falha ao desinstalar ${pkg.name}: ${tail.ifBlank { "exit ${out.code}" }}",
                                )
                            },
                            onFailure = { e -> onFinished(false, "Erro: ${e.message ?: "falha desconhecida"}") },
                        )
                    }
                },
            ) {
                Text("Desinstalar", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = { TextButton(enabled = !removing, onClick = onDismiss) { Text("Cancelar") } },
    )
}

// ── execução dentro do proot ────────────────────────────────────────────────

private val SAFE_PKG = Regex("[a-z0-9][a-z0-9+.-]*")

/** `dpkg -l` → pacotes efetivamente instalados (status `i?`), ordenados. */
private suspend fun listLinuxPackages(): List<LinuxPackage> {
    val proc = ubuntuProcess(command = listOf("/bin/bash", "--noprofile", "--norc", "-c", "dpkg -l 2>/dev/null"))
    val out = proc.readStdout()
    proc.awaitExit()
    return out.lineSequence()
        .mapNotNull { line ->
            val parts = line.trim().split(Regex("\\s+"))
            if (parts.size >= 3 && parts[0].length == 2 && parts[0][0] == 'i') {
                LinuxPackage(name = parts[1], version = parts[2])
            } else {
                null
            }
        }
        .distinctBy { it.name }
        .sortedBy { it.name.lowercase() }
        .toList()
}

/** Simulação: nomes que o `apt-get remove --purge` tiraria do sistema. */
private suspend fun simulateRemoval(name: String): List<String> {
    require(name.matches(SAFE_PKG)) { "nome de pacote inválido" }
    val proc =
        ubuntuProcess(
            command =
                listOf(
                    "/bin/bash",
                    "--noprofile",
                    "--norc",
                    "-c",
                    "DEBIAN_FRONTEND=noninteractive apt-get remove --purge -s -y $name 2>/dev/null",
                )
        )
    val out = proc.readStdout()
    proc.awaitExit()
    return out.lineSequence()
        .map { it.trim() }
        .filter { it.startsWith("Remv ") }
        .map { it.removePrefix("Remv ").trim() }
        .distinct()
        .toList()
}

private class RemoveResult(val code: Int, val output: String)

/** Desinstala de verdade. Código de saída ≠ 0 significa falha do apt. */
private suspend fun removePackage(name: String): RemoveResult {
    require(name.matches(SAFE_PKG)) { "nome de pacote inválido" }
    val proc =
        ubuntuProcess(
            command =
                listOf(
                    "/bin/bash",
                    "--noprofile",
                    "--norc",
                    "-c",
                    "DEBIAN_FRONTEND=noninteractive apt-get remove --purge -y -q $name 2>&1",
                )
        )
    val out = proc.readStdout()
    val code = proc.awaitExit()
    return RemoveResult(code, out)
}
