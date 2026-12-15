package com.v2ray.ang.ui.mobile.main

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Network
import android.os.Build
import kotlinx.coroutines.channels.Channel
import android.os.SystemClock
import android.os.PowerManager
import com.v2ray.ang.ui.mobile.compose.ShieldThemeManager
import com.v2ray.ang.ui.mobile.compose.ThemeManager
import com.v2ray.ang.ui.mobile.compose.shieldPalettes
import androidx.compose.ui.graphics.luminance
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.items
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.v2ray.ang.handler.SettingsManager
import kotlinx.coroutines.withTimeoutOrNull
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import kotlinx.coroutines.launch
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.v2ray.ang.ui.mobile.main.component.MainDestination
import com.v2ray.ang.ui.mobile.main.component.MainScreen
import com.v2ray.ang.vm.MainViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

private const val SESSION_FILE = "shield-vpn-session"
private data class RouteSample(val vpn: Boolean, val validated: Boolean, val internet: Boolean, val transport: String, val dnsCount: Int = 0, val ipv6Default: Boolean = false, val networkId: String? = null)

private fun routeSample(context: Context): RouteSample {
    return runCatching {
        val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = manager.activeNetwork
        val caps = manager.getNetworkCapabilities(network)
        val properties = manager.getLinkProperties(network)
        val vpn = caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
        RouteSample(vpn, caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true,
            caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true,
            when {
                caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true -> "Wi-Fi"
                caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true -> "Мобильная сеть"
                caps?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true -> "Ethernet"
                vpn -> "VPN (тип сети неизвестен)"
                else -> "Нет данных"
            }, properties?.dnsServers?.size ?: 0, properties?.routes?.any { it.isDefaultRoute && it.destination.address is java.net.Inet6Address } == true, network?.toString())
    }.getOrElse { RouteSample(false, false, false, "Нет данных") }
}

private fun clock(seconds: Long): String = String.format(Locale.ROOT, "%02d:%02d:%02d",
    seconds / 3600, seconds / 60 % 60, seconds % 60)

// A short, one-shot transition. Compose respects Android's animator duration scale.
@Composable
internal fun Modifier.shieldEnterMotion(): Modifier {
    var entered by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { entered = true }
    val fraction = animateFloatAsState(if (entered) 1f else 0f,
        animationSpec = tween(210, easing = FastOutSlowInEasing), label = "shield screen")
    return graphicsLayer {
        alpha = .78f + .22f * fraction.value
        translationY = 10.dp.toPx() * (1f - fraction.value)
    }
}

@Composable
private fun ShieldProgress(done: Int, total: Int) {
    val progress = animateFloatAsState(
        if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else 0f,
        animationSpec = tween(160, easing = FastOutSlowInEasing), label = "shield scan progress")
    LinearProgressIndicator(progress = { progress.value }, modifier = Modifier.fillMaxWidth())
}

@Composable
fun ShieldHome(model: MainViewModel, onAction: (MainAction) -> Unit, onNavigate: (MainDestination) -> Unit) {
    val state by model.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val colors = MaterialTheme.colorScheme
    val accent = colors.tertiary
    var servers by rememberSaveable { mutableStateOf(false) }
    var advancedServers by rememberSaveable { mutableStateOf(false) }
    var groupDetails by rememberSaveable { mutableStateOf(false) }
    var settings by rememberSaveable { mutableStateOf(false) }
    var appearance by rememberSaveable { mutableStateOf(false) }
    var directApps by rememberSaveable { mutableStateOf(false) }
    var bypassConfig by remember { mutableStateOf(readShieldBypass()) }
    var lastToggle by remember { mutableStateOf(-10000L) }
    var transitionUntil by remember { mutableStateOf(0L) }
    var transitionPending by remember { mutableStateOf(false) }
    LaunchedEffect(transitionUntil) {
        if (transitionUntil > 0) {
            delay((transitionUntil - SystemClock.elapsedRealtime()).coerceAtLeast(0L))
            transitionPending = false
        }
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            bypassConfig = withContext(Dispatchers.IO) { readShieldBypass() }
        }
    }
    val prefs = remember(context) { context.getSharedPreferences("shield_brain", Context.MODE_PRIVATE) }
    var mode by remember { mutableStateOf(runCatching {
        ShieldMode.valueOf(prefs.getString("mode_v5", "INTELLIGENCE") ?: "INTELLIGENCE")
    }.getOrDefault(ShieldMode.INTELLIGENCE)) }
    val power = remember(context) { context.getSystemService(Context.POWER_SERVICE) as PowerManager }
    var handoffs by remember { mutableStateOf(0) }
    var lastProbe by remember { mutableStateOf<Long?>(null) }
    var lastProbeAt by remember { mutableStateOf(0L) }
    var doctorOpen by rememberSaveable { mutableStateOf(false) }
    var subscriptionReport by remember { mutableStateOf<String?>(null) }
    var networkMessage by remember { mutableStateOf("Ожидание сети") }
    var probeNow by remember { mutableStateOf(false) }
    var autoRecovery by remember { mutableStateOf(prefs.getBoolean("recovery", false)) }
    var memoryRevision by remember { mutableStateOf(0) }
    var recoveryMessage by remember { mutableStateOf("Ожидание диагностики") }
    var confirmRecovery by remember { mutableStateOf(false) }
    val profilesFlow = remember(state.selectedGroupId) { model.serversForGroup(state.selectedGroupId) }
    val profiles by profilesFlow.collectAsStateWithLifecycle()
    val allProfilesFlow = remember { model.serversForGroup("") }
    val allProfiles by allProfilesFlow.collectAsStateWithLifecycle()
    val chosen = allProfiles.firstOrNull { it.guid == state.selectedGuid } ?: profiles.firstOrNull { it.guid == state.selectedGuid }
    val scanResults by model.shieldScanResults.collectAsStateWithLifecycle()
    val scanTotal by model.shieldScanTotal.collectAsStateWithLifecycle()
    val batchResults by model.shieldBatchResults.collectAsStateWithLifecycle()
    val scanGroup by model.shieldScanGroup.collectAsStateWithLifecycle()
    val scanPreparing by model.shieldScanPreparing.collectAsStateWithLifecycle()
    val scanActive by model.shieldScanActive.collectAsStateWithLifecycle()
    val batchBusy = scanActive || scanPreparing
    val deletingGroup by model.shieldDeletingGroup.collectAsStateWithLifecycle()
    val scanBusy = state.isTesting || batchBusy || deletingGroup != null
    var serverFilter by rememberSaveable { mutableStateOf(ShieldServerFilter.ALL) }
    var serverSearch by rememberSaveable { mutableStateOf("") }
    var nameRevision by remember { mutableIntStateOf(0) }
    var renameGroup by rememberSaveable { mutableStateOf<String?>(null) }
    var deleteGroup by rememberSaveable { mutableStateOf<String?>(null) }
    var renameText by rememberSaveable { mutableStateOf("") }
    val defaultGroupId = com.v2ray.ang.AppConfig.DEFAULT_SUBSCRIPTION_ID
    val defaultHasUrl = remember(state.groups, allProfiles, nameRevision) {
        !com.v2ray.ang.handler.MmkvManager.decodeSubscription(defaultGroupId)?.url.isNullOrBlank()
    }
    val groupNames = remember(state.groups, nameRevision, defaultHasUrl) {
        state.groups.associate { group ->
            group.id to (if (group.id.isEmpty()) "Все подписки" else
                prefs.getString("subscription_alias_" + group.id, null)?.takeIf { it.isNotBlank() }
                    ?: if (group.id == defaultGroupId && !defaultHasUrl) "Отдельные профили" else group.remarks.ifBlank { "Подписка" })
        }
    }
    fun openRename(id: String) {
        if (id.isEmpty()) return
        renameText = groupNames[id].orEmpty()
        renameGroup = id
    }
    val groupedProfiles = remember(allProfiles) {
        allProfiles.groupBy { it.profile.subscriptionId.ifEmpty { com.v2ray.ang.AppConfig.DEFAULT_SUBSCRIPTION_ID } }
    }
    val visibleGroups = remember(state.groups, groupedProfiles, defaultHasUrl) {
        state.groups.filter { group ->
            ShieldServerOrder.showGroup(group.id == defaultGroupId,
                groupedProfiles[group.id].orEmpty().size, defaultHasUrl)
        }
    }
    fun openGroup(id: String) {
        serverSearch = ""
        serverFilter = ShieldServerFilter.ALL
        onAction(MainAction.SelectGroup(id))
        advancedServers = false
        groupDetails = true
        servers = true
        settings = false
    }
    fun scanGroupNow(id: String) {
        model.startShieldGroupScan(id)
    }
    val bestGlobal = remember(allProfiles, scanResults) {
        allProfiles.filter { (scanResults[it.guid] ?: -1L) >= 0L }.minByOrNull { scanResults.getValue(it.guid) }
    }
    fun beginGlobalScan() {
        serverSearch = ""
        serverFilter = ShieldServerFilter.ALL
        model.startShieldScan(true)
    }

    var importOpen by remember { mutableStateOf(false) }
    var link by remember { mutableStateOf("") }
    var reveal by remember { mutableStateOf(false) }
    val galleryScope = rememberCoroutineScope()
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) galleryScope.launch {
            val text = withContext(Dispatchers.IO) {
                runCatching {
                    val options = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    context.contentResolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it, null, options) }
                    require(options.outWidth > 0 && options.outHeight > 0)
                    var sample = 1
                    while (maxOf(options.outWidth, options.outHeight) / sample > 3600 || (options.outWidth.toLong() / sample) * (options.outHeight.toLong() / sample) > 8_000_000L) sample *= 2
                    options.inJustDecodeBounds = false
                    options.inSampleSize = sample
                    val bitmap = context.contentResolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it, null, options) }
                    try {
                        bitmap?.let { image ->
                            val pixels = IntArray(image.width * image.height)
                            image.getPixels(pixels, 0, image.width, 0, 0, image.width, image.height)
                            ShieldQrDecoder.decodePixels(image.width, image.height, pixels)
                        }
                    }
                    finally { bitmap?.recycle() }
                }.getOrNull()
            }
            if (text.isNullOrBlank()) android.widget.Toast.makeText(context, "QR-код не распознан. Выберите более чёткое изображение.", android.widget.Toast.LENGTH_LONG).show()
            else model.offerShieldScan(text)
        }
    }
    val configFile = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) galleryScope.launch {
            val text = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        val out = java.io.ByteArrayOutputStream()
                        val buffer = ByteArray(8192)
                        while (true) {
                            val count = stream.read(buffer)
                            if (count < 0) break
                            require(out.size() + count <= 4_000_000)
                            out.write(buffer, 0, count)
                        }
                        out.toString("UTF-8")
                    }
                }.getOrNull()
            }
            if (text.isNullOrBlank()) android.widget.Toast.makeText(context, "Файл пуст, недоступен или больше 4 МБ.", android.widget.Toast.LENGTH_LONG).show()
            else model.offerShieldScan(text)
        }
    }
    var shareDevice by remember { mutableStateOf(false) }
    var shareRedirect by remember { mutableStateOf(false) }
    val scannedText by model.shieldScannedText.collectAsStateWithLifecycle()
    LaunchedEffect(scannedText) {
        scannedText?.let { text ->
            link = text
            reveal = false
            shareDevice = false
            shareRedirect = false
            advancedServers = false
            groupDetails = false
            settings = false
            servers = true
            importOpen = true
            model.consumeShieldScan(text)
        }
    }
    val alternateScanner = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            result.data?.getStringExtra("SCAN_RESULT")?.let { model.offerShieldScan(it) }
        }
    }
    var elapsed by remember { mutableStateOf<Long?>(null) }
    var route by remember { mutableStateOf<RouteSample?>(null) }
    val running = state.isRunning
    val hasProfile = !state.selectedGuid.isNullOrEmpty()
    LaunchedEffect(running, state.selectedGuid) {
        transitionPending = false
        confirmRecovery = false
        recoveryMessage = "Ожидание диагностики"
        lastProbe = null
        lastProbeAt = 0L
        handoffs = 0
        probeNow = false
    }

    // The timer is foreground-only and uses a cached monotonic session start.
    LaunchedEffect(running, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            elapsed = null
            var start: Long? = null
            var lastRead = -10000L
            while (running) {
                val now = SystemClock.elapsedRealtime()
                if (now - lastRead >= 5000L) {
                    lastRead = now
                    start = withContext(Dispatchers.IO) {
                        runCatching { File(context.noBackupFilesDir, SESSION_FILE).readText().trim().toLong() }
                            .getOrNull()?.takeIf { it > 0 && it <= now }
                    }
                }
                elapsed = start?.let { (now - it) / 1000 }
                delay(1000)
            }
        }
    }

    // Passive Android events, coalesced with a low-rate safety sample.
    // No wake lock, radio scan, DNS request or background service is added.
    LaunchedEffect(running, state.selectedGuid, mode, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val changes = Channel<Unit>(Channel.CONFLATED)
            val callback = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) { changes.trySend(Unit) }
                override fun onLost(network: Network) { changes.trySend(Unit) }
                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) { changes.trySend(Unit) }
            }
            val registered = if (Build.VERSION.SDK_INT >= 24) runCatching {
                manager.registerDefaultNetworkCallback(callback)
            }.isSuccess else false
            var previous: RouteSample? = null
            try {
                while (true) {
                    val current = withContext(Dispatchers.IO) { routeSample(context) }
                    val prior = previous
                    if (prior != null && (prior.networkId != current.networkId || prior.transport != current.transport)) {
                        if (running) { handoffs++; lastProbe = null; lastProbeAt = 0L }
                        networkMessage = "Сеть изменилась · туннель не перезапускается"
                    } else {
                        networkMessage = if (current.internet) "Сетевой маршрут доступен" else "Ожидание сетевого маршрута"
                    }
                    previous = current
                    route = current
                    val interval = ShieldPolicy.sampleMs(mode, power.isPowerSaveMode, running)
                    // Debounce bursts without permanently losing the next network event.
                    val minGap = if (power.isPowerSaveMode || mode == ShieldMode.ECO) 5000L else 2000L
                    val begin = SystemClock.elapsedRealtime()
                    withTimeoutOrNull(interval) { changes.receive() }
                    delay((minGap - (SystemClock.elapsedRealtime() - begin)).coerceAtLeast(0L))
                }
            } finally {
                if (registered) runCatching { manager.unregisterNetworkCallback(callback) }
                changes.close()
            }
        }
    }

    // Opt-in core probes only while foregrounded; the test uses Xray's configured
    // endpoints, not the Android route of the excluded VPN client itself.
    LaunchedEffect(running, autoRecovery, state.selectedGuid, mode, lifecycle) {
        if (!running || !autoRecovery) return@LaunchedEffect
        val guid = state.selectedGuid ?: return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var failures = 0
            var stable = 0
            var offered = false
            var lastNetwork: String? = null
            var lastKind: String? = null
            while (true) {
                delay(ShieldPolicy.probeMs(mode, power.isPowerSaveMode, failures, stable))
                if (offered) continue
                val before = model.uiState.value
                if (!before.isRunning || before.selectedGuid != guid || before.isTesting || !SettingsManager.isVpnMode()) continue
                val sample = withContext(Dispatchers.IO) { routeSample(context) }
                if (!sample.internet || sample.networkId == null) {
                    failures = 0; stable = 0; recoveryMessage = "Нет сетевого маршрута"; continue
                }
                if (lastNetwork != sample.networkId || lastKind != sample.transport) {
                    failures = 0; stable = 0
                    lastNetwork = sample.networkId; lastKind = sample.transport
                    delay(15000L)
                }
                val settled = withContext(Dispatchers.IO) { routeSample(context) }
                if (settled.networkId != sample.networkId || settled.transport != sample.transport || !settled.internet) continue
                if (model.uiState.value.selectedGuid != guid || !model.uiState.value.isRunning) continue
                probeNow = true
                val result = try { model.runShieldProbe() } finally { probeNow = false }
                val after = withContext(Dispatchers.IO) { routeSample(context) }
                if (model.uiState.value.selectedGuid != guid || !model.uiState.value.isRunning ||
                    after.networkId != settled.networkId || after.transport != settled.transport || !after.internet) {
                    failures = 0; stable = 0; lastProbe = null; lastProbeAt = 0L; recoveryMessage = "Сеть изменилась во время теста"; continue
                }
                if (result == null) {
                    failures = 0; stable = 0; recoveryMessage = "Нет подтверждённого результата"; continue
                }
                val delayMs = result.delayMillis
                lastProbe = delayMs
                lastProbeAt = SystemClock.elapsedRealtime()
                val key = memoryKey(guid, settled.transport)
                val n = prefs.getInt(key + "_n", 0).coerceIn(0, 1000)
                val good = prefs.getInt(key + "_g", 0).coerceIn(0, n)
                val previous = prefs.getLong(key + "_ms", 0)
                val nextN = if (n >= 1000) 501 else n + 1
                val nextGood = (if (n >= 1000) good / 2 else good) + if (delayMs >= 0L) 1 else 0
                prefs.edit().putInt(key + "_n", nextN).putInt(key + "_g", nextGood)
                    .putLong(key + "_ms", ShieldPolicy.latency(previous, delayMs)).apply()
                memoryRevision++
                if (delayMs >= 0L) {
                    stable = (stable + 1).coerceAtMost(10); failures = 0
                    recoveryMessage = if (previous > 0 && delayMs > previous * 2 && delayMs > previous + 200)
                        "Задержка выросла · наблюдаем" else "Тест успешен · ${delayMs} мс"
                } else {
                    stable = 0; failures++
                    recoveryMessage = "Неудачных тестов подряд: $failures"
                }
                if (ShieldPolicy.shouldOfferRecovery(failures, true, offered)) {
                    offered = true
                    confirmRecovery = true
                    recoveryMessage = "Повторные ошибки · предложено восстановление"
                }
            }
        }
    }

    BackHandler(enabled = appearance || servers || settings || doctorOpen || directApps) {
        if (doctorOpen) doctorOpen = false
        else if (directApps) directApps = false
        else if (appearance) appearance = false
        else if (advancedServers) advancedServers = false
        else if (servers && groupDetails) groupDetails = false
        else { servers = false; settings = false }
    }

    if (confirmRecovery && running) {
        AlertDialog(onDismissRequest = { confirmRecovery = false },
            title = { Text("Восстановить соединение?") },
            text = { Text("Перезапуск VPN может временно открыть обычное соединение, если в Android не включена блокировка без VPN. Продолжить?") },
            confirmButton = { TextButton(onClick = {
                confirmRecovery = false
                if (model.uiState.value.isRunning) onAction(MainAction.RestartService)
            }) { Text("Перезапуск") } },
            dismissButton = { TextButton(onClick = { confirmRecovery = false }) { Text("Отмена") } })
    }
    val health = ShieldEngine.health(running, elapsed != null, route?.internet,
        lastProbe?.takeIf { lastProbeAt > 0L && SystemClock.elapsedRealtime() - lastProbeAt <= 360_000L })
    if (doctorOpen) {
        val report = listOf(
            "Pixel Shield 6.2.0 beta",
            "Android API: " + Build.VERSION.SDK_INT,
            "Ядро: Xray",
            "Состояние: " + health.label,
            "Маршрут приложения: " + (route?.transport ?: "неизвестен"),
            "Android подтверждает интернет: " + (route?.validated?.toString() ?: "нет данных"),
            "VPN виден приложению: " + (route?.vpn?.toString() ?: "нет данных"),
            "DNS-серверов: " + (route?.dnsCount?.toString() ?: "нет данных"),
            "IPv6-маршрут: " + (route?.ipv6Default?.toString() ?: "нет данных"),
            "Смена сети: " + handoffs,
            "Сеть: " + networkMessage,
            "История проверок: " + (if (autoRecovery) recoveryMessage else "отключена"),
            "Диагностика: " + mode.label
        ).joinToString("\n")
        AlertDialog(onDismissRequest = { doctorOpen = false }, title = { Text("Connection Doctor") },
            text = { Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(report, fontSize = 13.sp)
                Spacer(Modifier.height(12.dp))
                Text("Это локальная диагностика, не тест утечек. Отчёт не включает адреса серверов, ссылки, HWID, IP или ключи.", fontSize = 12.sp, color = colors.onSurfaceVariant)
            } },
            confirmButton = { TextButton(onClick = {
                val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                cb.setPrimaryClip(android.content.ClipData.newPlainText("Shield Doctor", report))
                doctorOpen = false
            }) { Text("Копировать отчёт") } },
            dismissButton = { TextButton(onClick = { doctorOpen = false }) { Text("Закрыть") } })
    }
    subscriptionReport?.let { report ->
        AlertDialog(onDismissRequest = { subscriptionReport = null },
            title = { Text("Диагностика подписки") },
            text = { Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(report)
                Text("Это результат последнего обновления, а не проверка скорости VPN. Ссылки, токены и ID устройства не включаются в отчёт.",
                    color = colors.onSurfaceVariant, fontSize = 12.sp)
            } },
            confirmButton = { TextButton(onClick = {
                val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                cb.setPrimaryClip(android.content.ClipData.newPlainText("Shield subscription report", report))
                subscriptionReport = null
            }) { Text("Копировать") } },
            dismissButton = { TextButton(onClick = { subscriptionReport = null }) { Text("Закрыть") } })
    }
    if (importOpen) {
        val normalized = remember(link) { if (link.length <= 4_000_000) com.v2ray.ang.handler.ShieldImport.normalize(link) else "" }
        val format = remember(normalized) { ShieldEngine.classify(normalized) }
        val closeImport = { importOpen = false; link = ""; reveal = false; shareDevice = false; shareRedirect = false }
        AlertDialog(onDismissRequest = closeImport, title = { Text("Добавить подключение") },
            text = { Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("Вставьте ссылку, список конфигураций или используйте другой способ импорта.")
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(value = link, onValueChange = { link = it }, modifier = Modifier.fillMaxWidth(),
                    label = { Text("Личная ссылка / конфигурация") }, minLines = 1, maxLines = 4,
                    visualTransformation = if (reveal) VisualTransformation.None else PasswordVisualTransformation())
                TextButton(onClick = { reveal = !reveal }) { Text(if (reveal) "Скрыть" else "Показать") }
                if (link.isNotBlank()) Text(
                    if (link.length > 4_000_000) "Превышен лимит 4 МБ текста." else "Формат: " + format.label,
                    color = if (format == ShieldInput.ENCRYPTED || format == ShieldInput.HTTP || link.length > 4_000_000) colors.error else colors.onSurfaceVariant,
                    fontSize = 13.sp)
                if (format == ShieldInput.ENCRYPTED) Text("Запросите у провайдера открытый формат подписки; закрытая схема Happ не поддерживается.", fontSize = 12.sp, color = colors.error)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = shareDevice, onCheckedChange = { shareDevice = it })
                    Column(Modifier.weight(1f)) {
                        Text("Совместимость HWID")
                        Text("Для этой HTTPS-подписки: отправлять поставщику ID приложения на устройстве, модель и версию Android. Может занять место в лимите устройств. Повторный импорт без галочки отключает передачу. Happ и Pixel Shield могут считаться разными устройствами; если лимит исчерпан, попросите провайдера отвязать старое устройство. Не переустанавливайте приложение для сброса ID.", fontSize = 12.sp, color = colors.onSurfaceVariant)
                    }
                }
                if (shareDevice) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = shareRedirect, onCheckedChange = { shareRedirect = it })
                        Column(Modifier.weight(1f)) {
                            Text("HWID при перенаправлении")
                            Text("Разрешить отправку ID и модели также на другие HTTPS-адреса, куда перенаправляет провайдер. Только для доверенной подписки.", fontSize = 12.sp, color = colors.onSurfaceVariant)
                        }
                    }
                }
                FilledTonalButton(onClick = {
                    closeImport(); settings = false; servers = true; onAction(MainAction.ImportQRcode)
                }, modifier = Modifier.fillMaxWidth()) { Text("Сканировать QR-код") }
                TextButton(onClick = {
                    closeImport()
                    runCatching { alternateScanner.launch(Intent(context, com.v2ray.ang.ui.mobile.ScannerActivity::class.java)) }
                        .onFailure { android.widget.Toast.makeText(context, "Камера недоступна. Выберите QR из галереи.", android.widget.Toast.LENGTH_LONG).show() }
                }, modifier = Modifier.fillMaxWidth()) { Text("Альтернативная камера (плотные QR)") }
                OutlinedButton(onClick = {
                    closeImport(); gallery.launch("image/*")
                }, modifier = Modifier.fillMaxWidth()) { Text("QR-код из галереи") }
                OutlinedButton(onClick = {
                    val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                    val value = cb.primaryClip?.let { if (it.itemCount > 0) it.getItemAt(0).text?.toString() else null }
                    if (!value.isNullOrBlank()) { link = value; reveal = false }
                    else android.widget.Toast.makeText(context, "В буфере нет текста.", android.widget.Toast.LENGTH_SHORT).show()
                }, modifier = Modifier.fillMaxWidth()) { Text("Импорт из буфера обмена") }
                OutlinedButton(onClick = {
                    closeImport(); configFile.launch("*/*")
                }, modifier = Modifier.fillMaxWidth()) { Text("Импорт из файла") }
                TextButton(onClick = { closeImport(); onNavigate(MainDestination.Subscriptions) }) {
                    Text("Настройки подписок / User-Agent")
                }
                Text("Поддерживаются форматы Xray, Base64 и совместимые узлы Clash / sing-box. При ручном импорте неподдерживаемые узлы пропускаются. Правила маршрутизации других клиентов не переносятся. Не публикуйте личные ссылки.", fontSize = 12.sp, color = colors.onSurfaceVariant)
            } },
            confirmButton = { TextButton(enabled = link.isNotBlank() && link.length <= 4_000_000 && format != ShieldInput.ENCRYPTED, onClick = {
                val value = link.trim().trimStart('\uFEFF').trim()
                val consent = shareDevice
                val redirectConsent = shareDevice && shareRedirect
                closeImport(); settings = false; servers = true
                model.importShieldSubscription(value, consent, redirectConsent)
            }) { Text("Импорт") } },
            dismissButton = { TextButton(onClick = closeImport) { Text("Отмена") } })
    }
    if (directApps) {
        ShieldBypassScreen(context = context, running = running, busy = scanBusy || transitionPending,
            onBack = { directApps = false },
            onSaved = { saved ->
                bypassConfig = saved
                directApps = false
                if (model.uiState.value.isRunning) {
                    com.v2ray.ang.core.LauncherManager.restartService(context)
                }
                android.widget.Toast.makeText(context, "Исключения сохранены", android.widget.Toast.LENGTH_SHORT).show()
            })
        return
    }
    if (appearance) {
        ShieldAppearance { appearance = false }
        return
    }
    if (settings) {
        Scaffold(modifier = Modifier.shieldEnterMotion(), containerColor = colors.background) { padding ->
            Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(20.dp)) {
                TextButton(onClick = { settings = false }) { Text("‹  Главная") }
                Text("Настройки Shield", fontSize = 30.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(18.dp))
                Text("Приложение", fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                ShieldCard("Стиль и цвета", "Динамические цвета, светлая и тёмная тема", "Выбрать") { appearance = true }
                Spacer(Modifier.height(8.dp))
                ShieldCard("Подписки", "Обновление, автообновление, User-Agent и параметры", "Открыть") { onNavigate(MainDestination.Subscriptions) }
                Spacer(Modifier.height(8.dp))
                ShieldCard("Резервная копия", "Сохранение и восстановление конфигураций", "Открыть") { onNavigate(MainDestination.BackupRestore) }
                Spacer(Modifier.height(18.dp))
                Text("Подключение и защита", fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                ShieldCard("Постоянный VPN", "Системная блокировка соединений без VPN", "Android") { context.startActivity(Intent(Settings.ACTION_VPN_SETTINGS)) }
                Spacer(Modifier.height(8.dp))
                ShieldCard("Приложения без VPN", "Выбранные приложения подключаются напрямую", "Открыть") { directApps = true }
                Spacer(Modifier.height(8.dp))
                ShieldCard("Расширенное разделение трафика", "Выбор режима и списков приложений", "Открыть") { onNavigate(MainDestination.PerAppProxy) }
                Spacer(Modifier.height(8.dp))
                ShieldCard("Маршрутизация", "Правила подключения", "Открыть") { onNavigate(MainDestination.Routing) }
                Spacer(Modifier.height(8.dp))
                ShieldCard("Расширенные настройки", "Параметры ядра Xray", "Открыть") { onNavigate(MainDestination.Settings) }
                Spacer(Modifier.height(18.dp))
                Text("Диагностика", fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                ShieldCard("Проверка соединения", if (running) model.formatStatus(state.status) else "Доступно после запуска", "Тест",
                    enabled = running && !state.isTesting && !probeNow) { onAction(MainAction.TestCurrentServer) }
                Spacer(Modifier.height(8.dp))
                ShieldCard("Состояние сети", health.label + " · " + (route?.transport ?: "Нет измерения"), "Отчёт") { doctorOpen = true }
                Spacer(Modifier.height(8.dp))
                if (running) {
                    ShieldCard("Перезапуск VPN", "Может временно прервать связь", "Перезапуск") { confirmRecovery = true }
                    Spacer(Modifier.height(8.dp))
                }
                ShieldToggle("Умная диагностика", "По желанию: проверка Xray при открытом приложении, локальная история и рекомендации.", autoRecovery) {
                    autoRecovery = it; prefs.edit().putBoolean("recovery", it).apply()
                }
                if (autoRecovery) {
                    Spacer(Modifier.height(8.dp))
                    Text("Частота проверок", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ShieldMode.entries.forEach { option ->
                            FilterChip(selected = mode == option, onClick = {
                                mode = option; prefs.edit().putString("mode_v5", option.name).apply()
                            }, label = { Text(option.label, fontSize = 11.sp) })
                        }
                    }
                    Text("Частота влияет только на диагностику, а не на скорость VPN.", fontSize = 12.sp, color = colors.onSurfaceVariant)
                    Spacer(Modifier.height(8.dp))
                    ShieldCard("История диагностики", "Удаляет только локальные оценки сети", "Сбросить") {
                        val editor = prefs.edit()
                        prefs.all.keys.filter { it.startsWith("score_") }.forEach { editor.remove(it) }
                        editor.apply(); memoryRevision++
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text("Pixel Shield VPN · 6.2.0 beta", color = colors.onSurfaceVariant, fontSize = 12.sp)
            }
        }
        return
    }

    deleteGroup?.let { id ->
        val title = groupNames[id].orEmpty().ifBlank { "Подписка" }
        val count = groupedProfiles[id].orEmpty().size
        val active = running && chosen?.let {
            it.profile.subscriptionId.ifEmpty { com.v2ray.ang.AppConfig.DEFAULT_SUBSCRIPTION_ID } == id
        } == true
        AlertDialog(
            onDismissRequest = { if (deletingGroup == null) deleteGroup = null },
            icon = { ShieldRowIcon("delete:" + id, "globe", Modifier.size(44.dp)) },
            title = { Text("Удалить подписку?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(title, fontWeight = FontWeight.SemiBold)
                    Text("Подписка и все её профили ($count) будут удалены с этого устройства. Оплаченная подписка у провайдера не отменяется.")
                    if (active) Text("Сначала отключите VPN, чтобы удалить текущую подписку.", color = colors.error)
                    else if (scanBusy || transitionPending) Text("Остановите проверку или дождитесь переключения VPN.", color = colors.onSurfaceVariant)
                }
            },
            confirmButton = {
                TextButton(enabled = !active && !scanBusy && !transitionPending && state.groups.any { it.id == id },
                    onClick = {
                        model.deleteShieldSubscription(id) {
                            prefs.edit().remove("subscription_alias_" + id).apply()
                            nameRevision++
                            deleteGroup = null
                            if (servers) groupDetails = false
                        }
                    }, colors = ButtonDefaults.textButtonColors(contentColor = colors.error)) {
                    Text(if (deletingGroup == id) "Удаление…" else "Удалить")
                }
            },
            dismissButton = {
                TextButton(enabled = deletingGroup == null, onClick = { deleteGroup = null }) { Text("Отмена") }
            }
        )
    }
    renameGroup?.let { id ->
        AlertDialog(onDismissRequest = { renameGroup = null },
            title = { Text("Название подписки") },
            text = {
                Column {
                    OutlinedTextField(value = renameText, onValueChange = { renameText = it.take(80) },
                        singleLine = true, label = { Text("Своё название") }, modifier = Modifier.fillMaxWidth())
                    Text("Меняется только название в Pixel Shield. Ссылка, серверы и HWID остаются прежними.",
                        fontSize = 12.sp, color = colors.onSurfaceVariant)
                }
            },
            confirmButton = {
                TextButton(enabled = renameText.isNotBlank(), onClick = {
                    prefs.edit().putString("subscription_alias_" + id, renameText.trim()).apply()
                    nameRevision++
                    renameGroup = null
                }) { Text("Сохранить") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        prefs.edit().remove("subscription_alias_" + id).apply()
                        nameRevision++
                        renameGroup = null
                    }) { Text("Сбросить") }
                    TextButton(onClick = { renameGroup = null }) { Text("Отмена") }
                }
            })
    }
    if (servers && !advancedServers && !groupDetails) {
        Scaffold(modifier = Modifier.shieldEnterMotion(), containerColor = colors.background) { padding ->
            LazyColumn(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp), contentPadding = PaddingValues(bottom = 20.dp)) {
                item {
                    TextButton(onClick = { servers = false }) { Text("‹  Главная") }
                    Text("Серверы", fontSize = 30.sp, fontWeight = FontWeight.Bold)
                    Text("${visibleGroups.count { it.id.isNotEmpty() }} групп · ${allProfiles.size} профилей", color = colors.onSurfaceVariant)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(onClick = { importOpen = true }, modifier = Modifier.weight(1f)) { Text("+ Добавить") }
                        OutlinedButton(onClick = { onAction(MainAction.ImportQRcode) }, modifier = Modifier.weight(1f)) { Text("QR-код") }
                    }
                    ShieldScanPanel(batchBusy, scanPreparing, scanTotal, batchResults,
                        canScan = !scanBusy && allProfiles.isNotEmpty(), onScan = { beginGlobalScan() },
                        onCancel = { model.cancelShieldScan() }, scopeName = scanGroup?.let { groupNames[it] ?: "Подписка" })
                    Spacer(Modifier.height(12.dp))
                    Text("Подписки", fontWeight = FontWeight.SemiBold, fontSize = 19.sp)
                }
                items(visibleGroups, key = { "group:" + it.id }) { group ->
                    val members = if (group.id.isEmpty()) allProfiles else groupedProfiles[group.id].orEmpty()
                    ShieldSubscriptionRow(group.id, groupNames[group.id].orEmpty().ifBlank { "Подписка" },
                        members.map { scanResults[it.guid] }, members.map { it.profile.remarks }, scanBusy, batchBusy && (scanGroup == group.id || scanGroup == ""),
                        selected = chosen?.let { group.id.isNotEmpty() && (it.profile.subscriptionId.ifEmpty { com.v2ray.ang.AppConfig.DEFAULT_SUBSCRIPTION_ID }) == group.id } == true,
                        onOpen = { openGroup(group.id) }, onScan = { scanGroupNow(group.id) },
                        onLongPress = if (group.id.isNotEmpty()) ({ haptic.performHapticFeedback(HapticFeedbackType.LongPress); deleteGroup = group.id }) else null)
                }
                item {
                    ShieldCard("Управление подписками", "Редактирование, обновление и настройки", "Открыть") { onNavigate(MainDestination.Subscriptions) }
                    Spacer(Modifier.height(6.dp))
                    ShieldCard("Все инструменты", "Расширенные настройки профилей", "Открыть") { advancedServers = true }
                }
            }
        }
        return
    }
    if (servers && !advancedServers) {
        val activeGroup = state.selectedGroupId
        val visible = remember(profiles, scanResults, serverFilter, serverSearch) {
            profiles.filter { item ->
                ShieldServerOrder.matches(serverFilter, scanResults[item.guid]) &&
                    (serverSearch.isBlank() || item.profile.remarks.contains(serverSearch, true) ||
                        item.profile.configType.name.contains(serverSearch, true))
            }.sortedWith(compareBy<com.v2ray.ang.dto.entities.ServersCache> { ShieldServerOrder.rank(scanResults[it.guid]) }
                .thenBy { ShieldServerOrder.delayOrder(scanResults[it.guid]) }
                .thenBy { it.profile.remarks.lowercase(Locale.ROOT) })
        }
        val bestVisible = profiles.filter { (scanResults[it.guid] ?: -1L) >= 0L }.minByOrNull { scanResults.getValue(it.guid) }
        Scaffold(modifier = Modifier.shieldEnterMotion(), containerColor = colors.background) { padding ->
            LazyColumn(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 16.dp)) {
                item {
                    TextButton(onClick = { groupDetails = false }) { Text("‹  Подписки") }
                    Text(if (activeGroup.isEmpty()) "Все подписки" else groupNames[activeGroup].orEmpty().ifBlank { "Подписка" }, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                    Text("${profiles.size} профилей", color = colors.onSurfaceVariant)
                    if (activeGroup.isNotEmpty()) {
                        TextButton(onClick = { openRename(activeGroup) }) { Text("Переименовать подписку") }
                        TextButton(onClick = {
                            subscriptionReport = com.v2ray.ang.handler.MmkvManager.decodeSettingsString("shield_sub_report_" + activeGroup)
                                ?: "Нет сохранённого отчёта. Обновите эту подписку."
                        }) { Text("Диагностика подписки") }
                    }
                }
                item {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(onClick = { importOpen = true }, modifier = Modifier.weight(1f)) { Text("+ Добавить") }
                        OutlinedButton(onClick = { onAction(MainAction.ImportQRcode) }, modifier = Modifier.weight(1f)) { Text("QR-код") }
                    }
                    ShieldScanPanel(batchBusy, scanPreparing, scanTotal, batchResults,
                        canScan = !scanBusy && profiles.isNotEmpty(), onScan = { scanGroupNow(activeGroup) },
                        onCancel = { model.cancelShieldScan() },
                        scopeName = scanGroup?.let { groupNames[it] ?: "Подписка" },
                        actionLabel = if (activeGroup.isEmpty()) "Проверить все подписки" else "Проверить эту подписку")
                    if (bestVisible != null) {
                        Spacer(Modifier.height(8.dp))
                        ShieldCard("Лучший по последнему тесту", bestVisible.profile.remarks.ifBlank { "Сервер" } +
                            " · " + ShieldServerOrder.label(scanResults[bestVisible.guid]), "Выбрать",
                            enabled = !scanBusy && bestVisible.guid != state.selectedGuid) {
                            onAction(MainAction.SelectServer(bestVisible.guid))
                        }
                    }
                }
                item {
                    OutlinedButton(onClick = {
                        if (activeGroup.isNotEmpty()) model.updateSubscriptionsOnly(activeGroup)
                        else onAction(MainAction.UpdateSubscriptions)
                    }, enabled = !scanBusy,
                        modifier = Modifier.fillMaxWidth()) { Text(if (activeGroup.isEmpty()) "Обновить все подписки" else "Обновить подписку") }
                    OutlinedTextField(value = serverSearch, onValueChange = { serverSearch = it },
                        modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("Поиск профиля") })
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ShieldServerFilter.entries.forEach { f ->
                            val count = profiles.count { ShieldServerOrder.matches(f, scanResults[it.guid]) }
                            FilterChip(selected = serverFilter == f, onClick = { serverFilter = f },
                                label = { Text("${f.title} · $count", fontSize = 12.sp) })
                        }
                    }
                    Text("Успешные тесты сверху, по задержке. Ошибка теста не означает, что сервер навсегда нерабочий.",
                        fontSize = 12.sp, color = colors.onSurfaceVariant)
                }
                if (visible.isEmpty()) item {
                    Text("Нет профилей с выбранным фильтром.", color = colors.onSurfaceVariant, modifier = Modifier.padding(vertical = 12.dp))
                }
                items(visible, key = { it.guid }) { item ->
                    val delay = scanResults[item.guid]
                    val group = groupNames[item.profile.subscriptionId.ifEmpty { com.v2ray.ang.AppConfig.DEFAULT_SUBSCRIPTION_ID }].orEmpty()
                    val statusColor = when {
                        delay == null -> colors.onSurfaceVariant
                        delay < 0 -> colors.error
                        else -> colors.tertiary
                    }
                    val rowColor by animateColorAsState(
                        if (item.guid == state.selectedGuid) colors.primaryContainer else colors.surfaceContainer,
                        animationSpec = tween(180), label = "server selected")
                    Card(colors = CardDefaults.cardColors(containerColor = rowColor),
                        shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()
                            .animateItem(fadeInSpec = tween(120), fadeOutSpec = tween(100),
                                placementSpec = spring(dampingRatio = 1f, stiffness = 500f))) {
                        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            ShieldRowIcon("profile:" + item.guid, "signal", Modifier.size(40.dp))
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(item.profile.remarks.ifBlank { "Сервер" }, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                                Text(listOf(group, item.profile.configType.name).filter { it.isNotBlank() }.joinToString(" · "),
                                    color = colors.onSurfaceVariant, fontSize = 12.sp)
                                Text(ShieldServerOrder.label(delay) + if (item.guid == bestVisible?.guid) " · Лучший пинг" else "",
                                    color = statusColor, fontWeight = FontWeight.Medium, fontSize = 13.sp)
                            }
                            TextButton(onClick = { onAction(MainAction.SelectServer(item.guid)) },
                                enabled = !scanBusy && item.guid != state.selectedGuid) {
                                Text(if (item.guid == state.selectedGuid) "Выбран" else "Выбрать")
                            }
                        }
                    }
                }
                item {
                    TextButton(onClick = { onNavigate(MainDestination.Subscriptions) }) { Text("Управление подписками") }
                    TextButton(onClick = { advancedServers = true }) { Text("Все инструменты и редактирование") }
                }
            }
        }
        return
    }
    if (servers) {
        Column(Modifier.fillMaxSize().shieldEnterMotion()) {
            Surface(color = colors.surfaceContainer) {
                Row(Modifier.fillMaxWidth().statusBarsPadding().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { advancedServers = false }) { Text("‹  Серверы") }
                    Text("Расширенные", fontWeight = FontWeight.SemiBold)
                }
            }
            Box(Modifier.weight(1f)) { MainScreen(model, onAction, onNavigate) }
        }
        return
    }

    Scaffold(modifier = Modifier.shieldEnterMotion(), containerColor = colors.background,
        bottomBar = {
            Surface(color = colors.background) {
                Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(vertical = 2.dp),
                    contentAlignment = Alignment.Center) {
                    TextButton(onClick = { settings = true }) {
                        Text("⚙  Настройки", fontSize = 13.sp, color = colors.onSurfaceVariant)
                    }
                }
            }
        }
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
            contentPadding = PaddingValues(top = 12.dp, bottom = 16.dp)) {
            item {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Surface(color = colors.surfaceContainerHigh, shape = RoundedCornerShape(18.dp), modifier = Modifier.size(48.dp)) {
                            Box(contentAlignment = Alignment.Center) {
                                androidx.compose.foundation.Image(painter = androidx.compose.ui.res.painterResource(com.v2ray.ang.R.drawable.shield_logo), contentDescription = null,
                                    modifier = Modifier.size(40.dp))
                            }
                        }
                        Column(Modifier.padding(start = 12.dp).weight(1f)) {
                            Text("Pixel Shield", fontSize = 26.sp, fontWeight = FontWeight.Bold)
                            Text("Личный VPN  ·  6.2.0 beta", color = colors.onSurfaceVariant, fontSize = 13.sp)
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    Text(if (transitionPending) "Переключение…" else if (running) "VPN запущен" else "VPN отключён", fontSize = 28.sp, fontWeight = FontWeight.SemiBold,
                        color = if (running) accent else colors.onBackground)
                    Text(if (running) health.label else "Подключитесь к своему серверу", color = colors.onSurfaceVariant, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(18.dp))
                    val track = colors.outlineVariant
                    val progress = if (running) ((elapsed ?: 0L) % 60L).toInt() else 0
                    val darkRing = colors.background.luminance() < .4f
                    val ringPalette = remember(darkRing) {
                        if (darkRing) listOf(Color(0xFF8AB4F8), Color(0xFF81C995), Color(0xFFFDD663),
                            Color(0xFFF28B82), Color(0xFF8AB4F8))
                        else listOf(Color(0xFF4285F4), Color(0xFF188038), Color(0xFFE5A000),
                            Color(0xFFEA4335), Color(0xFF4285F4))
                    }
                    val ringActivation = animateFloatAsState(if (running) 1f else 0f,
                        animationSpec = tween(320), label = "VPN gradient activation")
                    val halo = animateColorAsState(
                        if (running) ringPalette.first().copy(alpha = .18f) else colors.surfaceContainer,
                        animationSpec = tween(280), label = "VPN halo")
                    val buttonColor = animateColorAsState(
                        if (running) colors.tertiaryContainer else colors.surfaceContainerHigh,
                        animationSpec = tween(280), label = "VPN button")
                    val buttonText = animateColorAsState(
                        if (running) colors.onTertiaryContainer else colors.onSurface,
                        animationSpec = tween(220), label = "VPN text")
                    val interaction = remember { MutableInteractionSource() }
                    val pressed by interaction.collectIsPressedAsState()
                    val buttonScale = animateFloatAsState(if (pressed) .95f else 1f,
                        animationSpec = spring(dampingRatio = .8f, stiffness = 650f), label = "VPN press")
                    Box(Modifier.size(204.dp)
                        .background(Brush.radialGradient(listOf(halo.value, colors.background)), CircleShape),
                        contentAlignment = Alignment.Center) {
                        Canvas(Modifier.matchParentSize().padding(5.dp)) {
                            val stroke = 8.dp.toPx()
                            val inset = stroke / 2
                            val arcSize = Size(size.width - stroke, size.height - stroke)
                            val strength = ringActivation.value
                            val gradient = Brush.sweepGradient(ringPalette, center = center)
                            val arcStyle = Stroke(stroke, cap = StrokeCap.Round)
                            // Clock starts at twelve. The gradient itself stays still;
                            // only elapsed seconds and the short connect transition redraw it.
                            rotate(-90f) {
                                for (i in 0 until 60) {
                                    val angle = i * 6f
                                    drawArc(color = track, startAngle = angle, sweepAngle = 3.2f,
                                        useCenter = false, topLeft = Offset(inset, inset), size = arcSize, style = arcStyle)
                                    if (strength > 0f) {
                                        val lit = i < progress
                                        drawArc(brush = gradient, startAngle = angle, sweepAngle = 3.2f,
                                            useCenter = false, topLeft = Offset(inset, inset), size = arcSize,
                                            alpha = strength * if (lit) 1f else .32f, style = arcStyle)
                                    }
                                }
                            }
                        }
                        Button(onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            val now = SystemClock.elapsedRealtime()
                            if (now - lastToggle >= 1500L) {
                                lastToggle = now
                                if (running || hasProfile) {
                                    transitionPending = true
                                    transitionUntil = now + 8000L
                                    onAction(MainAction.ToggleService)
                                } else importOpen = true
                            }
                        }, enabled = !transitionPending, interactionSource = interaction,
                            modifier = Modifier.size(158.dp).graphicsLayer {
                                scaleX = buttonScale.value
                                scaleY = buttonScale.value
                            }, shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(containerColor = buttonColor.value,
                                contentColor = buttonText.value,
                                disabledContainerColor = buttonColor.value.copy(alpha = .75f),
                                disabledContentColor = buttonText.value)) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("⏻", fontSize = 43.sp, lineHeight = 46.sp)
                                Text(if (running) elapsed?.let(::clock) ?: "—:—:—" else "00:00:00", fontSize = 23.sp, fontWeight = FontWeight.SemiBold)
                                Text(if (running) "Отключить" else "Включить", fontSize = 13.sp)
                            }
                        }
                    }

                    if (chosen != null) {
                        Text(chosen.profile.remarks.ifBlank { "Профиль выбран" } +
                            (scanResults[chosen.guid]?.takeIf { it >= 0 }?.let { " · $it мс" } ?: ""),
                            color = colors.onSurfaceVariant, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Spacer(Modifier.height(12.dp))
                }
            }
            item {
                val count = (bypassConfig.directPackages - context.packageName).size
                Surface(shape = RoundedCornerShape(24.dp), color = colors.surfaceContainer,
                    modifier = Modifier.fillMaxWidth().clickable { directApps = true }) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        ShieldRowIcon("direct-apps", "apps", Modifier.size(40.dp))
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Приложения без VPN", fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                            Text(when {
                                bypassConfig.selectiveProxy -> "Выборочный режим VPN"
                                !bypassConfig.enabled || count == 0 -> "Нет исключений"
                                else -> "Напрямую: $count"
                            }, color = colors.onSurfaceVariant, fontSize = 12.sp)
                        }
                        Text("›", fontSize = 24.sp, color = colors.onSurfaceVariant)
                    }
                }
            }
            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Мои подписки", fontWeight = FontWeight.SemiBold, fontSize = 20.sp,
                        modifier = Modifier.weight(1f))
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = { importOpen = true }, modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp)) {
                        Text("+ Подписка", maxLines = 1, fontSize = 13.sp)
                    }
                    FilledTonalButton(onClick = { onAction(MainAction.ImportQRcode) }, modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp)) {
                        ShieldRowIcon("quick:qr", "qr", Modifier.size(24.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("QR-сканер", maxLines = 1, fontSize = 13.sp)
                    }
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = { groupDetails = false; servers = true }, modifier = Modifier.weight(1f)) {
                        Text("Все подписки", fontSize = 13.sp)
                    }
                    TextButton(onClick = { if (batchBusy) model.cancelShieldScan() else beginGlobalScan() },
                        enabled = batchBusy || (!scanBusy && allProfiles.isNotEmpty()), modifier = Modifier.weight(1f)) {
                        Text(if (batchBusy) "Стоп" else "Пинг всех", fontSize = 13.sp)
                    }
                }
                if (batchBusy) {
                    if (scanPreparing || scanTotal == 0) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    else ShieldProgress(batchResults.size, scanTotal)
                    Text(if (scanPreparing) "Подготовка…" else "${batchResults.size} / $scanTotal",
                        color = colors.onSurfaceVariant, fontSize = 12.sp)
                }
            }
            items(visibleGroups.filter { it.id.isNotEmpty() }, key = { "home:" + it.id }) { group ->
                val members = groupedProfiles[group.id].orEmpty()
                ShieldSubscriptionRow(group.id, groupNames[group.id].orEmpty().ifBlank { "Подписка" },
                    members.map { scanResults[it.guid] }, members.map { it.profile.remarks }, scanBusy, batchBusy && (scanGroup == group.id || scanGroup == ""),
                    selected = chosen?.let { (it.profile.subscriptionId.ifEmpty { com.v2ray.ang.AppConfig.DEFAULT_SUBSCRIPTION_ID }) == group.id } == true,
                    onOpen = { openGroup(group.id) }, onScan = { scanGroupNow(group.id) },
                        onLongPress = if (group.id.isNotEmpty()) ({ haptic.performHapticFeedback(HapticFeedbackType.LongPress); deleteGroup = group.id }) else null)
            }
        }
    }

}

@Composable
private fun ShieldRowIcon(key: String, kind: String, modifier: Modifier = Modifier) {
    val dark = MaterialTheme.colorScheme.background.luminance() < .4f
    val backgrounds = if (dark) listOf(Color(0xFF254664), Color(0xFF314E3B), Color(0xFF584563),
        Color(0xFF604726), Color(0xFF62404B), Color(0xFF254F51)) else
        listOf(Color(0xFFD4E5FF), Color(0xFFD5F0DC), Color(0xFFEADDF9), Color(0xFFFFE6B9), Color(0xFFFFDCE6), Color(0xFFC9EEEE))
    val foregrounds = if (dark) listOf(Color(0xFFB7D7FF), Color(0xFFBDECC8), Color(0xFFE7CAFF),
        Color(0xFFFFD597), Color(0xFFFFC5D6), Color(0xFFA9E5E5)) else
        listOf(Color(0xFF234C83), Color(0xFF245A38), Color(0xFF66428A), Color(0xFF754B08), Color(0xFF883D57), Color(0xFF195B60))
    val i = Math.floorMod(key.hashCode(), backgrounds.size)
    val fg = foregrounds[i]
    Box(modifier.background(backgrounds[i], RoundedCornerShape(15.dp)), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(24.dp)) {
            val w = size.width
            val h = size.height
            val stroke = 1.8.dp.toPx()
            when (kind) {
                "globe" -> {
                    drawCircle(fg, radius = w * .42f, style = Stroke(stroke))
                    drawOval(fg, topLeft = Offset(w * .29f, h * .08f), size = Size(w * .42f, h * .84f), style = Stroke(stroke))
                    drawLine(fg, Offset(w * .1f, h * .5f), Offset(w * .9f, h * .5f), stroke)
                }
                "apps" -> {
                    for (x in 0..1) for (y in 0..1) {
                        drawRoundRect(fg, topLeft = Offset(w * (.11f + x * .44f), h * (.11f + y * .44f)),
                            size = Size(w * .34f, h * .34f),
                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(w * .08f))
                    }
                }
                "qr" -> {
                    val unit = w / 7f
                    for ((x, y) in listOf(0 to 0, 4 to 0, 0 to 4)) {
                        val origin = Offset(x * unit, y * unit)
                        drawRect(fg, topLeft = origin, size = Size(3 * unit, 3 * unit), style = Stroke(stroke * .7f))
                        drawRect(fg, topLeft = origin + Offset(unit, unit), size = Size(unit, unit))
                    }
                    for ((x, y) in listOf(4 to 4, 6 to 4, 5 to 5, 4 to 6, 6 to 6))
                        drawRect(fg, topLeft = Offset(x * unit, y * unit), size = Size(unit, unit))
                }
                "signal" -> {
                    for (n in 0..2) drawLine(fg, Offset(w * (.22f + n * .28f), h * .82f),
                        Offset(w * (.22f + n * .28f), h * (.57f - n * .2f)), stroke * 1.7f, StrokeCap.Round)
                }
                else -> {
                    val p = androidx.compose.ui.graphics.Path().apply {
                        moveTo(w * .5f, h * .08f); lineTo(w * .87f, h * .23f)
                        lineTo(w * .82f, h * .64f); quadraticBezierTo(w * .75f, h * .83f, w * .5f, h * .94f)
                        quadraticBezierTo(w * .25f, h * .83f, w * .18f, h * .64f)
                        lineTo(w * .13f, h * .23f); close()
                    }
                    drawPath(p, fg, style = Stroke(stroke))
                    drawLine(fg, Offset(w * .32f, h * .5f), Offset(w * .46f, h * .64f), stroke, StrokeCap.Round)
                    drawLine(fg, Offset(w * .46f, h * .64f), Offset(w * .69f, h * .36f), stroke, StrokeCap.Round)
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ShieldSubscriptionRow(id: String, name: String, results: List<Long?>, profileNames: List<String>, busy: Boolean,
                                  testingThis: Boolean, selected: Boolean, onOpen: () -> Unit, onScan: () -> Unit,
                                  onLongPress: (() -> Unit)? = null) {
    val colors = MaterialTheme.colorScheme
    val bestIndex = remember(results) { ShieldServerOrder.bestIndex(results) }
    val best = bestIndex?.let { results[it] }
    val bestName = bestIndex?.let { profileNames.getOrNull(it) }?.ifBlank { "Сервер" }
    val ok = results.count { it != null && it >= 0 }
    val failed = results.count { it != null && it < 0 }
    val unknown = results.size - ok - failed
    val rowColor by animateColorAsState(if (selected) colors.primaryContainer else colors.surfaceContainer,
        animationSpec = tween(180), label = "subscription selected")
    Surface(color = rowColor,
        shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).combinedClickable(onClick = onOpen, onLongClick = onLongPress,
                onLongClickLabel = if (onLongPress != null) "Удалить подписку" else null).heightIn(min = 60.dp),
                verticalAlignment = Alignment.CenterVertically) {
                ShieldRowIcon("subscription:" + id, "globe", Modifier.size(44.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(name, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text("${results.size} проф. · $ok успешн. · $failed ошибок" + if (unknown > 0) " · $unknown без теста" else "",
                        color = colors.onSurfaceVariant, fontSize = 11.sp, maxLines = 2)
                    if (best != null) {
                        val dark = colors.background.luminance() < .4f
                        Surface(color = if (dark) Color(0xFF254D37) else Color(0xFFD8F3DE),
                            shape = RoundedCornerShape(12.dp)) {
                            Text("↓ $best мс", fontSize = 15.sp, fontWeight = FontWeight.Bold,
                                color = if (dark) Color(0xFFBDECC8) else Color(0xFF205B36),
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp))
                        }
                        Text((if (unknown > 0 || testingThis) "Лучший из проверенных" else "Лучший пинг") +
                            (bestName?.let { " · $it" } ?: ""),
                            fontSize = 11.sp, color = colors.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    } else {
                        Text(if (testingThis) "Проверяется…" else if (failed > 0 && unknown == 0) "Нет успешных тестов" else "Без результатов",
                            fontSize = 12.sp, color = if (failed > 0 && unknown == 0) colors.error else colors.onSurfaceVariant)
                    }
                    if (testingThis && best != null) Text("Проверено ${ok + failed} из ${results.size}…",
                        fontSize = 11.sp, color = colors.onSurfaceVariant)
                }
                Text("›", fontSize = 23.sp, color = colors.onSurfaceVariant, modifier = Modifier.padding(horizontal = 4.dp))
            }
            Spacer(Modifier.width(4.dp))
            FilledTonalButton(onClick = onScan, enabled = !busy && results.isNotEmpty(),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)) { Text("Пинг", fontSize = 13.sp) }
        }
    }
}

@Composable
private fun ShieldScanPanel(busy: Boolean, preparing: Boolean, total: Int, results: Map<String, Long>,
                            canScan: Boolean, onScan: () -> Unit, onCancel: () -> Unit,
                            scopeName: String? = null, actionLabel: String = "Проверить все подписки") {
    val colors = MaterialTheme.colorScheme
    val ok = results.values.count { it >= 0 }
    val fail = results.values.count { it < 0 }
    Card(colors = CardDefaults.cardColors(containerColor = colors.surfaceContainer),
        shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text("Проверка профилей", fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
            if (scopeName != null) Text("Последняя группа: " + scopeName.ifBlank { "Все подписки" }, color = colors.onSurfaceVariant, fontSize = 12.sp)
            Text("Реальный тест Xray через каждый профиль. Неудачный сетевой тест повторяется один раз.", color = colors.onSurfaceVariant, fontSize = 12.sp)
            Spacer(Modifier.height(8.dp))
            Text(if (preparing) "Подготовка списка…" else if (total > 0) "Последний тест: ${results.size} / $total · рабочие $ok · ошибки $fail" else "Ещё не проверено",
                fontSize = 13.sp, color = colors.onSurface)
            if (busy) {
                Spacer(Modifier.height(8.dp))
                if (preparing || total == 0) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                else ShieldProgress(results.size, total)
            }
            Spacer(Modifier.height(8.dp))
            Button(onClick = if (busy) onCancel else onScan, enabled = busy || canScan, modifier = Modifier.fillMaxWidth()) {
                Text(if (busy) "Остановить проверку" else actionLabel)
            }
            Text("Проверки запускаются вручную; серверы не удаляются автоматически.", fontSize = 12.sp, color = colors.onSurfaceVariant)
        }
    }
}

@Composable
private fun ShieldCard(title: String, subtitle: String, action: String, enabled: Boolean = true, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Card(colors = CardDefaults.cardColors(containerColor = colors.surfaceContainer), shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            ShieldRowIcon(title, when {
                title.contains("Сервер") || title.contains("Подписк", true) || title.contains("профил", true) -> "globe"
                title.contains("Провер") || title.contains("Doctor") || title.contains("Network") || title.contains("Recovery") -> "signal"
                else -> "shield"
            }, Modifier.size(40.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                Spacer(Modifier.height(4.dp))
                Text(subtitle, fontSize = 13.sp, color = colors.onSurfaceVariant)
            }
            TextButton(onClick = onClick, enabled = enabled) { Text(action) }
        }
    }
}

private fun memoryKey(guid: String, transport: String): String = "score_v5_" + guid + "_" + transport

@Composable
private fun ShieldToggle(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Card(colors = CardDefaults.cardColors(containerColor = colors.surfaceContainer), shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Text(subtitle, fontSize = 13.sp, color = colors.onSurfaceVariant)
            }
            Spacer(Modifier.width(10.dp))
            Switch(checked = checked, onCheckedChange = onChange)
        }
    }
}

@Composable
private fun ShieldAppearance(onBack: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val current by ShieldThemeManager.palette.collectAsStateWithLifecycle()
    val mode by ThemeManager.themeMode.collectAsStateWithLifecycle()
    Scaffold(modifier = Modifier.shieldEnterMotion(), containerColor = colors.background) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(20.dp)) {
            TextButton(onClick = onBack) { Text("‹  Назад") }
            Text("Стиль и цвета", fontSize = 32.sp, fontWeight = FontWeight.Bold)
            Text("Выбери настроение своего VPN", color = colors.onSurfaceVariant)
            Spacer(Modifier.height(22.dp))
            Text("Оформление", fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("0" to "Система", "1" to "Светлая", "2" to "Тёмная").forEach { (id, label) ->
                    FilterChip(selected = mode == id, onClick = {
                        if (current == "amoled" && id != "2") ShieldThemeManager.select("mint")
                        ThemeManager.setThemeMode(id)
                    }, label = { Text(label, fontSize = 12.sp) })
                }
            }
            Spacer(Modifier.height(20.dp))
            Text("Палитра", fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(12.dp))
            shieldPalettes.chunked(2).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    row.forEach { palette ->
                        val selected = current == palette.id
                        Card(onClick = { ShieldThemeManager.select(palette.id) }, modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(28.dp),
                            colors = CardDefaults.cardColors(containerColor = if (selected) colors.primaryContainer else colors.surfaceContainer)) {
                            Column(Modifier.fillMaxWidth().padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Box(Modifier.fillMaxWidth().height(100.dp).background(palette.night, RoundedCornerShape(20.dp)),
                                    contentAlignment = Alignment.Center) {
                                    Canvas(Modifier.size(76.dp)) {
                                        drawCircle(palette.deep, radius = size.minDimension * .48f)
                                        drawArc(palette.preview, -90f, 275f, false, style = Stroke(7.dp.toPx(), cap = StrokeCap.Round))
                                        drawCircle(palette.pale, radius = size.minDimension * .23f)
                                    }
                                    if (selected) Surface(color = palette.pale, shape = CircleShape,
                                        modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).size(24.dp)) {
                                        Box(contentAlignment = Alignment.Center) { Text("✓", color = palette.deep, fontWeight = FontWeight.Bold) }
                                    }
                                }
                                Spacer(Modifier.height(9.dp))
                                Text(palette.title, fontWeight = FontWeight.SemiBold, fontSize = 14.sp,
                                    color = if (selected) colors.onPrimaryContainer else colors.onSurface)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
            Text("Цвета сохраняются на устройстве. Смена оформления не перезапускает VPN.", fontSize = 13.sp, color = colors.onSurfaceVariant)
        }
    }
}
