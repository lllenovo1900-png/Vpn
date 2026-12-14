package com.v2ray.ang.ui.mobile.main

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.SystemClock
import android.os.PowerManager
import com.v2ray.ang.ui.mobile.compose.ShieldThemeManager
import com.v2ray.ang.ui.mobile.compose.ThemeManager
import com.v2ray.ang.ui.mobile.compose.shieldPalettes
import androidx.compose.ui.graphics.luminance
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.v2ray.ang.handler.SettingsManager
import kotlinx.coroutines.withTimeoutOrNull
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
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
private data class RouteSample(val vpn: Boolean, val validated: Boolean, val internet: Boolean, val transport: String, val dnsCount: Int = 0, val ipv6Default: Boolean = false)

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
            }, properties?.dnsServers?.size ?: 0, properties?.routes?.any { it.isDefaultRoute && it.destination.address is java.net.Inet6Address } == true)
    }.getOrElse { RouteSample(false, false, false, "Нет данных") }
}

private fun clock(seconds: Long): String = String.format(Locale.ROOT, "%02d:%02d:%02d",
    seconds / 3600, seconds / 60 % 60, seconds % 60)

@Composable
fun ShieldHome(model: MainViewModel, onAction: (MainAction) -> Unit, onNavigate: (MainDestination) -> Unit) {
    val state by model.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val colors = MaterialTheme.colorScheme
    val accent = colors.tertiary
    var servers by rememberSaveable { mutableStateOf(false) }
    var advancedServers by rememberSaveable { mutableStateOf(false) }
    var settings by rememberSaveable { mutableStateOf(false) }
    var appearance by rememberSaveable { mutableStateOf(false) }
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
    val prefs = remember(context) { context.getSharedPreferences("shield_brain", Context.MODE_PRIVATE) }
    var eco by remember { mutableStateOf(prefs.getBoolean("eco", true)) }
    var autoRecovery by remember { mutableStateOf(prefs.getBoolean("recovery", false)) }
    var memoryRevision by remember { mutableStateOf(0) }
    var recoveryMessage by remember { mutableStateOf("Ожидание диагностики") }
    var confirmRecovery by remember { mutableStateOf(false) }
    val profilesFlow = remember(state.selectedGroupId) { model.serversForGroup(state.selectedGroupId) }
    val profiles by profilesFlow.collectAsStateWithLifecycle()
    val chosen = profiles.firstOrNull { it.guid == state.selectedGuid }

    var importOpen by remember { mutableStateOf(false) }
    var link by remember { mutableStateOf("") }
    var reveal by remember { mutableStateOf(false) }
    var elapsed by remember { mutableStateOf<Long?>(null) }
    var route by remember { mutableStateOf<RouteSample?>(null) }
    var pulse by remember { mutableStateOf<List<RouteSample>>(emptyList()) }
    var pulseOpen by rememberSaveable { mutableStateOf(false) }
    val running = state.isRunning
    val hasProfile = !state.selectedGuid.isNullOrEmpty()
    LaunchedEffect(running, state.selectedGuid) {
        transitionPending = false
        confirmRecovery = false
        recoveryMessage = "Ожидание диагностики"
    }

    LaunchedEffect(running, state.selectedGuid, eco, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
        elapsed = null
        pulse = emptyList()
        route = null
        var lastSample = 0L
        var sessionStart: Long? = null
        var lastSessionRead = -10000L
        while (true) {
            val now = SystemClock.elapsedRealtime()
            if (running && (sessionStart == null || now - lastSessionRead >= 5000L)) {
                lastSessionRead = now
                sessionStart = withContext(Dispatchers.IO) {
                    runCatching { File(context.noBackupFilesDir, SESSION_FILE).readText().trim().toLong() }
                        .getOrNull()?.takeIf { it > 0 && it <= now }
                }
            }
            elapsed = if (running) sessionStart?.let { (now - it) / 1000 } else null
            val saver = (context.getSystemService(Context.POWER_SERVICE) as PowerManager).isPowerSaveMode
            val interval = if (eco && saver) 20000L else if (eco) 10000L else 5000L
            if (lastSample == 0L || now - lastSample >= interval) {
                lastSample = now
                val current = withContext(Dispatchers.IO) { routeSample(context) }
                route = current
                if (running) {
                    pulse = (pulse + current).takeLast(12)
                    val guid = state.selectedGuid
                    if (!guid.isNullOrBlank() && current.vpn) {
                        val key = memoryKey(guid, current.transport)
                        val total = prefs.getInt(key + "_n", 0).coerceIn(0, 1000)
                        val good = prefs.getInt(key + "_g", 0).coerceIn(0, total)
                        // A bounded rolling approximation, not an absolute security score.
                        val nextTotal = if (total >= 1000) 501 else total + 1
                        val nextGood = (if (total >= 1000) good / 2 else good) + if (current.internet && current.validated) 1 else 0
                        prefs.edit().putInt(key + "_n", nextTotal).putInt(key + "_g", nextGood).apply()
                        memoryRevision++
                    }
                }
            }
            delay(if (running) 1000 else 5000)
        }
        }
    }

    // Optional real connectivity tests, only while the UI is visible.
    // Never start a stopped VPN, never rotate servers automatically, and allow at most
    // one restart per visible monitoring session. The tests use upstream test settings.
    LaunchedEffect(running, autoRecovery, state.selectedGuid, lifecycle) {
        if (!running || !autoRecovery) return@LaunchedEffect
        val guid = state.selectedGuid
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var consecutive = 0
            var attempted = false
            while (true) {
                delay(60000)
                val before = model.uiState.value
                if (!before.isRunning || before.selectedGuid != guid || before.isTesting || !SettingsManager.isVpnMode()) continue
                val sample = withContext(Dispatchers.IO) { routeSample(context) }
                if (!sample.vpn || !sample.internet) { consecutive = 0; recoveryMessage = "Нет подходящего VPN-маршрута для проверки"; continue }
                if (attempted) continue
                onAction(MainAction.TestCurrentServer)
                val result = withTimeoutOrNull(25000L) {
                    delay(1000)
                    var answer: MainStatus.ConnectionTest? = null
                    while (answer == null) {
                        val current = model.uiState.value
                        if (!current.isRunning || current.selectedGuid != guid) return@withTimeoutOrNull null
                        answer = current.status as? MainStatus.ConnectionTest
                        if (answer == null || current.isTesting) { answer = null; delay(500) }
                    }
                    answer
                }
                if (result == null) { consecutive = 0; recoveryMessage = "Тест не завершён; автоматический перезапуск не выполняется"; continue }
                consecutive = if (result.result.delayMillis < 0) consecutive + 1 else 0
                recoveryMessage = if (consecutive == 0) "Последний тест успешен" else "Неудачных тестов подряд: $consecutive"
                val current = model.uiState.value
                if (consecutive >= 2 && current.isRunning && current.selectedGuid == guid && SettingsManager.isVpnMode()) {
                    // Ask rather than silently interrupting traffic; always-on/lockdown is controlled by Android.
                    attempted = true
                    confirmRecovery = true
                    recoveryMessage = "Два неудачных теста: предложено восстановление"
                }
            }
        }
    }

    BackHandler(enabled = appearance || servers || settings) {
        if (appearance) appearance = false
        else if (advancedServers) advancedServers = false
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
    if (appearance) {
        ShieldAppearance { appearance = false }
        return
    }
    if (settings) {
        Scaffold(containerColor = colors.background) { padding ->
            Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(20.dp)) {
                TextButton(onClick = { settings = false }) { Text("‹  Главная") }
                Text("Настройки Shield", fontSize = 30.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(18.dp))
                ShieldCard("Стиль и цвета", "8 палитр · светлая, тёмная и системная тема", "Выбрать") { appearance = true }
                Spacer(Modifier.height(10.dp))
                ShieldToggle("Battery Sense", "Реже проверять сеть при экономии энергии. Диагностика приостанавливается вне открытого экрана.", eco) {
                    eco = it; prefs.edit().putBoolean("eco", it).apply()
                }
                Spacer(Modifier.height(10.dp))
                ShieldToggle("Smart Recovery", "Проверка соединения раз в минуту на открытом экране. После двух ошибок предложит перезапуск. Использует заданный в настройках адрес проверки.", autoRecovery) {
                    autoRecovery = it; prefs.edit().putBoolean("recovery", it).apply()
                }
                Spacer(Modifier.height(10.dp))
                ShieldCard("Privacy Radar", "Проверить постоянный VPN и блокировку без VPN", "Android") { context.startActivity(Intent(Settings.ACTION_VPN_SETTINGS)) }
                Spacer(Modifier.height(10.dp))
                ShieldCard("Раздельное туннелирование", "Выбор приложений", "Открыть") { onNavigate(MainDestination.PerAppProxy) }
                Spacer(Modifier.height(10.dp))
                ShieldCard("Подписки", "Управление и обновление", "Открыть") { onNavigate(MainDestination.Subscriptions) }
                Spacer(Modifier.height(10.dp))
                ShieldCard("Маршрутизация", "Правила подключения", "Открыть") { onNavigate(MainDestination.Routing) }
                Spacer(Modifier.height(10.dp))
                ShieldCard("Расширенные настройки", "Настройки ядра Xray / v2rayNG", "Открыть") { onNavigate(MainDestination.Settings) }
                Spacer(Modifier.height(10.dp))
                ShieldCard("Сброс Network Brain", "Удаляет только локальные оценки сети", "Сбросить") {
                    val editor = prefs.edit()
                    prefs.all.keys.filter { it.startsWith("score_") }.forEach { editor.remove(it) }
                    editor.apply(); memoryRevision++
                }
            }
        }
        return
    }
    if (servers && !advancedServers) {
        val category = route?.transport ?: "Нет данных"
        val revision = memoryRevision
        val best = remember(profiles, category, revision) {
            profiles.mapNotNull { item ->
                val key = memoryKey(item.guid, category)
                val n = prefs.getInt(key + "_n", 0)
                val good = prefs.getInt(key + "_g", 0)
                if (n >= 5) item to (good + 2.0) / (n + 4.0) else null
            }.maxByOrNull { it.second }?.first
        }
        Scaffold(containerColor = colors.background) { padding ->
            Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp)) {
                TextButton(onClick = { servers = false }) { Text("‹  Главная") }
                Text("Серверы", fontSize = 30.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                Text("Network Brain · $category", color = colors.onSurfaceVariant)
                if (best != null) {
                    ShieldCard("Рекомендация", best.profile.remarks.ifBlank { "Сервер" }, "Выбрать") { onAction(MainAction.SelectServer(best.guid)) }
                } else Text("Рекомендация появится после локальных наблюдений.", fontSize = 13.sp, color = colors.onSurfaceVariant)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = { onAction(MainAction.UpdateSubscriptions) }) { Text("Обновить") }
                    TextButton(onClick = { advancedServers = true }) { Text("Все инструменты") }
                }
                var groupsOpen by remember { mutableStateOf(false) }
                Box {
                    OutlinedButton(onClick = { groupsOpen = true }) { Text(state.groups.firstOrNull { it.id == state.selectedGroupId }?.remarks ?: "Группа серверов") }
                    DropdownMenu(expanded = groupsOpen, onDismissRequest = { groupsOpen = false }) {
                        state.groups.forEach { group -> DropdownMenuItem(text = { Text(group.remarks.ifBlank { "Все" }) },
                            onClick = { groupsOpen = false; onAction(MainAction.SelectGroup(group.id)) }) }
                    }
                }
                Spacer(Modifier.height(8.dp))
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(profiles, key = { it.guid }) { item ->
                        val key = memoryKey(item.guid, category)
                        val n = prefs.getInt(key + "_n", 0)
                        val g = prefs.getInt(key + "_g", 0)
                        val stats = if (n >= 5) " · ${100 * g / n}% успешных наблюдений ($n)" else " · мало данных"
                        val latency = if (item.testDelayMillis > 0) " · ${item.testDelayMillis} мс" else ""
                        ShieldCard(item.profile.remarks.ifBlank { "Сервер" }, item.profile.configType.name + latency + stats,
                            if (item.guid == state.selectedGuid) "Выбран" else "Выбрать", item.guid != state.selectedGuid) {
                            onAction(MainAction.SelectServer(item.guid))
                        }
                    }
                }
                TextButton(onClick = { advancedServers = true }) { Text("Импорт, редактирование и проверка серверов") }
            }
        }
        return
    }
    if (servers) {
        Column(Modifier.fillMaxSize()) {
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

    Scaffold(containerColor = colors.background,
        bottomBar = {
            Surface(color = colors.surfaceContainer, shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)) {
                Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 8.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly) {
                    Button(onClick = {}, colors = ButtonDefaults.buttonColors(containerColor = colors.primaryContainer, contentColor = colors.onPrimaryContainer)) { Text("Главная") }
                    TextButton(onClick = { servers = true }) { Text("Серверы") }
                    TextButton(onClick = { settings = true }) { Text("Настройки") }
                }
            }
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Surface(color = colors.tertiaryContainer, shape = RoundedCornerShape(18.dp), modifier = Modifier.size(48.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(painter = androidx.compose.ui.res.painterResource(com.v2ray.ang.R.drawable.shield_brand), contentDescription = null,
                            modifier = Modifier.size(32.dp), tint = colors.onTertiaryContainer)
                    }
                }
                Column(Modifier.padding(start = 12.dp).weight(1f)) {
                    Text("Pixel Shield", fontSize = 26.sp, fontWeight = FontWeight.Bold)
                    Text("Личный VPN  ·  4.0", color = colors.onSurfaceVariant, fontSize = 13.sp)
                }
                TextButton(onClick = { appearance = true }) { Text("◐", fontSize = 25.sp) }
            }
            Spacer(Modifier.height(24.dp))
            Text(if (transitionPending) "Переключение…" else if (running) "VPN запущен" else "VPN отключён", fontSize = 28.sp, fontWeight = FontWeight.SemiBold,
                color = if (running) accent else colors.onBackground)
            Text(if (running) "Время работы туннеля" else "Подключитесь к своему серверу", color = colors.onSurfaceVariant, textAlign = TextAlign.Center)
            Spacer(Modifier.height(18.dp))
            val track = colors.outlineVariant
            val progress = if (running) ((elapsed ?: 0L) % 60L).toFloat() / 60f else 0f
            Box(Modifier.size(228.dp).background(Brush.radialGradient(listOf(
                if (running) accent.copy(alpha = .22f) else colors.surfaceContainer, colors.background)), CircleShape),
                contentAlignment = Alignment.Center) {
                Canvas(Modifier.matchParentSize().padding(5.dp)) {
                    val stroke = 8.dp.toPx()
                    val inset = stroke / 2
                    val arcSize = Size(size.width - stroke, size.height - stroke)
                    for (i in 0 until 60) {
                        drawArc(color = if (running && i < (progress * 60).toInt()) accent else track,
                            startAngle = -90f + i * 6f, sweepAngle = 3.2f, useCenter = false,
                            topLeft = Offset(inset, inset), size = arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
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
                }, enabled = !transitionPending, modifier = Modifier.size(174.dp), shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = if (running) colors.tertiaryContainer else colors.surfaceContainerHigh,
                        contentColor = if (running) colors.onTertiaryContainer else colors.onSurface)) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("⏻", fontSize = 43.sp, lineHeight = 46.sp)
                        Text(if (running) elapsed?.let(::clock) ?: "—:—:—" else "00:00:00", fontSize = 23.sp, fontWeight = FontWeight.SemiBold)
                        Text(if (running) "Отключить" else "Включить", fontSize = 13.sp)
                    }
                }
            }
            Spacer(Modifier.height(18.dp))
            Card(colors = CardDefaults.cardColors(containerColor = colors.surfaceContainer), shape = RoundedCornerShape(28.dp),
                modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(18.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Пульс соединения", fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
                            Text("Локальная диагностика Android · Battery Sense", fontSize = 12.sp, color = colors.onSurfaceVariant)
                        }
                        TextButton(onClick = { pulseOpen = !pulseOpen }) { Text(if (pulseOpen) "Свернуть" else "Что это?") }
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        repeat(12) { index ->
                            val sample = pulse.getOrNull(index - (12 - pulse.size))
                            val color = when {
                                sample == null -> colors.outlineVariant
                                sample.vpn && sample.validated -> if (colors.background.luminance() < .4f) Color(0xFF82E6A6) else Color(0xFF20763F)
                                sample.internet -> Color(0xFFE5AD56)
                                else -> colors.error
                            }
                            Box(Modifier.weight(1f).height(18.dp).background(color, RoundedCornerShape(5.dp)))
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(if (running) "Маршрут приложения: ${route?.transport ?: "Проверка…"}" else "Активируется при запуске VPN",
                        fontSize = 14.sp, color = colors.onSurface)
                    if (running) Text(if (route?.validated == true) "Android подтверждает доступ к интернету" else "Доступ к интернету не подтверждён",
                        fontSize = 12.sp, color = colors.onSurfaceVariant)
                    if (pulseOpen) {
                        Spacer(Modifier.height(8.dp))
                        Text("Каждые 5–20 секунд на открытом экране фиксируется состояние сети приложения. В режиме экономии проверки реже. Зелёный: Android видит VPN и доступ к интернету; янтарный: есть сетевой маршрут, но оба признака не подтверждены; красный: нет признака интернета. Серый: ещё нет измерения. Данные не отправляются нашим кодом на сервер и не доказывают отсутствие утечек. При исключении самого VPN-клиента его маршрут может отличаться от других приложений.",
                            fontSize = 13.sp, color = colors.onSurfaceVariant)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            ShieldCard("Сервер", if (hasProfile) chosen?.profile?.remarks?.ifBlank { "Профиль выбран" } ?: "Профиль выбран" else "Добавьте VLESS или подписку", "Выбрать") { servers = true }
            Spacer(Modifier.height(8.dp))
            ShieldCard("Подписка", "Импорт VLESS или HTTPS", "Добавить") { importOpen = true }
            Spacer(Modifier.height(8.dp))
            ShieldCard("Проверка соединения", if (running) model.formatStatus(state.status) else "Доступно после запуска", "Тест", enabled = running) { onAction(MainAction.TestCurrentServer) }
            Spacer(Modifier.height(16.dp))
            ShieldCard("Smart Recovery", if (autoRecovery) recoveryMessage else "По желанию: проверка и предложение восстановления", "Настроить") { settings = true }
            Spacer(Modifier.height(8.dp))
            if (running) {
                ShieldCard("Восстановление", "Перезапуск выбранного профиля может временно прервать связь", "Перезапуск") { confirmRecovery = true }
                Spacer(Modifier.height(8.dp))
            }
            val radar = route
            ShieldCard("Privacy Radar", if (radar == null) "Нет измерения" else
                "Маршрут: ${radar.transport} · VPN: ${if (radar.vpn) "виден" else "не виден"} · DNS: ${radar.dnsCount} · IPv6-маршрут: ${if (radar.ipv6Default) "есть" else "нет"}",
                "Android") { context.startActivity(Intent(Settings.ACTION_VPN_SETTINGS)) }
            Text("Сведения о маршруте приложения, а не тест на утечки.", fontSize = 12.sp, color = colors.onSurfaceVariant)
            Spacer(Modifier.height(12.dp))
            Text("Защита", Modifier.fillMaxWidth().padding(start = 4.dp), fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            ShieldCard("Постоянный VPN", "Системная блокировка соединений без VPN", "Android") { context.startActivity(Intent(Settings.ACTION_VPN_SETTINGS)) }
            Spacer(Modifier.height(8.dp))
            ShieldCard("Исключения", "Настройте туннелирование приложений", "Открыть") { onNavigate(MainDestination.PerAppProxy) }
            Spacer(Modifier.height(18.dp))
            Text("Независимый клиент • v2rayNG / Xray", color = colors.onSurfaceVariant, fontSize = 12.sp, textAlign = TextAlign.Center)
        }
    }
    if (importOpen) {
        AlertDialog(onDismissRequest = { importOpen = false; link = ""; reveal = false }, title = { Text("Добавить подписку") },
            text = { Column {
                Text("Вставьте VLESS-ссылку или HTTPS-адрес. Не публикуйте его.")
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(value = link, onValueChange = { link = it }, modifier = Modifier.fillMaxWidth(),
                    label = { Text("Личная ссылка") }, singleLine = true,
                    visualTransformation = if (reveal) VisualTransformation.None else PasswordVisualTransformation())
                TextButton(onClick = { reveal = !reveal }) { Text(if (reveal) "Скрыть ссылку" else "Показать ссылку") }
            } },
            confirmButton = { TextButton(enabled = link.trim().let { it.startsWith("vless://") || it.startsWith("https://") }, onClick = {
                val value = link.trim()
                link = ""
                reveal = false
                importOpen = false
                onAction(MainAction.ImportBatchConfig(value))
                servers = true
            }) { Text("Импорт") } },
            dismissButton = { TextButton(onClick = { importOpen = false; link = ""; reveal = false }) { Text("Отмена") } })
    }
}

@Composable
private fun ShieldCard(title: String, subtitle: String, action: String, enabled: Boolean = true, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Card(colors = CardDefaults.cardColors(containerColor = colors.surfaceContainer), shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                Spacer(Modifier.height(4.dp))
                Text(subtitle, fontSize = 13.sp, color = colors.onSurfaceVariant)
            }
            TextButton(onClick = onClick, enabled = enabled) { Text(action) }
        }
    }
}

private fun memoryKey(guid: String, transport: String): String = "score_" + guid + "_" + transport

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
    Scaffold(containerColor = colors.background) { padding ->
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
