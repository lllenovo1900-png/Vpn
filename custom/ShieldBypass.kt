package com.v2ray.ang.ui.mobile.main

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import com.v2ray.ang.AppConfig
import com.v2ray.ang.dto.AppInfo
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.util.AppManagerUtil
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

internal fun readShieldBypass(): ShieldBypassConfig = ShieldBypassConfig(
    MmkvManager.decodeSettingsBool(AppConfig.PREF_PER_APP_PROXY, false),
    MmkvManager.decodeSettingsBool(AppConfig.PREF_BYPASS_APPS, false),
    MmkvManager.decodeSettingsStringSet(AppConfig.PREF_PER_APP_PROXY_SET)?.toSet().orEmpty()
)

private fun writeShieldBypass(config: ShieldBypassConfig): Boolean =
    MmkvManager.encodeSettings(AppConfig.PREF_PER_APP_PROXY_SET, config.packages.toMutableSet()) &&
    MmkvManager.encodeSettings(AppConfig.PREF_BYPASS_APPS, config.bypass) &&
    MmkvManager.encodeSettings(AppConfig.PREF_PER_APP_PROXY, config.enabled)

@Composable
internal fun ShieldBypassScreen(
    context: Context,
    running: Boolean,
    busy: Boolean,
    onBack: () -> Unit,
    onSaved: (ShieldBypassConfig) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val original = remember { readShieldBypass() }
    var selected by rememberSaveable { mutableStateOf(ArrayList(original.directPackages - context.packageName)) }
    var query by rememberSaveable { mutableStateOf("") }
    var showSystem by rememberSaveable { mutableStateOf(false) }
    var selectedOnly by rememberSaveable { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    var apps by remember { mutableStateOf<List<AppInfo>>(emptyList()) }
    var loadFailed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    BackHandler(enabled = saving) {}
    LaunchedEffect(context) {
        try {
            apps = AppManagerUtil.loadNetworkAppList(context)
                .filter { it.packageName != context.packageName }
                .distinctBy { it.packageName }
                .sortedWith(compareBy<AppInfo> { it.isSystemApp }
                    .thenBy { it.appName.lowercase(Locale.ROOT) })
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            loadFailed = true
        } finally {
            loading = false
        }
    }
    val missing = remember(apps, selected) {
        val installed = apps.mapTo(HashSet()) { it.packageName }
        selected.filter { it !in installed }.map { AppInfo(it, it, false, 0) }
    }
    val visible = remember(apps, missing, selected, query, selectedOnly, showSystem) {
        (apps + missing).filter { app ->
            (!selectedOnly || app.packageName in selected) &&
            (showSystem || query.isNotBlank() || !app.isSystemApp || app.packageName in selected) &&
            (query.isBlank() || app.appName.contains(query, true) || app.packageName.contains(query, true))
        }
    }
    val requested = ShieldBypassPolicy.requested(selected.toSet(), context.packageName)
    val changed = requested != original && (selected.isNotEmpty() || original.enabled || original.directPackages.isNotEmpty())
    Scaffold(modifier = Modifier.shieldEnterMotion(), containerColor = colors.background,
        bottomBar = {
            Surface(color = colors.surfaceContainer) {
                Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Выбрано: ${selected.size}", modifier = Modifier.weight(1f), fontSize = 14.sp)
                    Button(onClick = { confirm = true },
                        enabled = changed && !loading && !loadFailed && !saving && !busy) {
                        Text(if (saving) "Сохранение…" else "Сохранить")
                    }
                }
            }
        }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            contentPadding = PaddingValues(bottom = 16.dp)) {
            item {
                TextButton(onClick = onBack, enabled = !saving) { Text("‹  Назад") }
                Text("Приложения без VPN", fontSize = 28.sp, fontWeight = FontWeight.Bold)
                Text("Отметьте приложения, которые должны подключаться напрямую. Остальные будут использовать VPN.",
                    color = colors.onSurfaceVariant, fontSize = 14.sp)
                Spacer(Modifier.height(6.dp))
                Text("Выбранные приложения используют обычный IP. Системная блокировка соединений без VPN может препятствовать их работе.",
                    color = colors.onSurfaceVariant, fontSize = 12.sp)
                if (original.selectiveProxy) {
                    Spacer(Modifier.height(6.dp))
                    Text("Сейчас включён расширенный режим «только выбранные через VPN». Сохранение заменит его режимом исключений.",
                        color = colors.error, fontSize = 13.sp)
                }
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(value = query, onValueChange = { query = it }, singleLine = true,
                    modifier = Modifier.fillMaxWidth(), label = { Text("Поиск приложения") })
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = selectedOnly, onClick = { selectedOnly = !selectedOnly },
                        label = { Text("Выбранные") })
                    FilterChip(selected = showSystem, onClick = { showSystem = !showSystem },
                        label = { Text("Системные") })
                }
                if (busy) Text("Завершите проверку серверов или переключение VPN перед сохранением.", color = colors.error, fontSize = 12.sp)
                if (loading) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                if (loadFailed) Text("Не удалось загрузить список приложений.", color = colors.error)
                error?.let { Text(it, color = colors.error, fontSize = 13.sp) }
                if (!loading && !loadFailed && visible.isEmpty()) Text("Нет приложений по выбранному фильтру.", color = colors.onSurfaceVariant)
            }
            items(visible, key = { it.packageName }) { app ->
                val checked = app.packageName in selected
                Surface(shape = RoundedCornerShape(20.dp),
                    color = if (checked) colors.secondaryContainer else colors.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth().toggleable(value = checked, role = Role.Checkbox,
                        enabled = !saving, onValueChange = { value ->
                            selected = ArrayList(if (value) selected.toSet() + app.packageName else selected.toSet() - app.packageName)
                        }).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        val icon by produceState<ImageBitmap?>(null, app.packageName) {
                            value = withContext(Dispatchers.IO) {
                                runCatching { context.packageManager.getApplicationIcon(app.packageName)
                                    .toBitmap(96, 96).asImageBitmap() }.getOrNull()
                            }
                        }
                        Box(Modifier.size(42.dp).background(colors.surfaceContainerHighest, RoundedCornerShape(12.dp)),
                            contentAlignment = Alignment.Center) {
                            val bitmap = icon
                            if (bitmap != null) Image(bitmap, contentDescription = null, modifier = Modifier.size(36.dp))
                            else Text(app.appName.take(1).uppercase(), fontWeight = FontWeight.Bold)
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(app.appName, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(if (checked) "Напрямую · без VPN" else app.packageName,
                                fontSize = 12.sp, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Checkbox(checked = checked, onCheckedChange = null)
                    }
                }
            }
        }
    }
    if (confirm) {
        AlertDialog(onDismissRequest = { confirm = false },
            title = { Text("Применить исключения?") },
            text = { Text("Без VPN: ${selected.size} приложений. Остальные — через VPN." +
                (if (original.selectiveProxy) "\nТекущий режим выборочного проксирования будет заменён." else "") +
                (if (running) "\nVPN будет кратковременно перезапущен; без системной блокировки часть трафика может пройти напрямую." else "")) },
            confirmButton = {
                TextButton(enabled = !busy && !saving, onClick = {
                    confirm = false
                    saving = true
                    error = null
                    scope.launch {
                        try {
                            val saved = withContext(Dispatchers.IO) {
                                if (readShieldBypass() != original) false
                                else {
                                    val ok = runCatching { writeShieldBypass(requested) }.getOrDefault(false)
                                    if (!ok) runCatching { writeShieldBypass(original) }
                                    ok
                                }
                            }
                            if (saved) onSaved(requested)
                            else error = "Не удалось сохранить. Откройте список заново и проверьте настройки."
                        } finally {
                            saving = false
                        }
                    }
                }) { Text("Применить") }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Отмена") } })
    }
}
