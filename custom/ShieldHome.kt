package com.v2ray.ang.ui.mobile.main

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.SystemClock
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
private data class RouteSample(val vpn: Boolean, val validated: Boolean, val internet: Boolean, val transport: String)

private fun routeSample(context: Context): RouteSample {
    return runCatching {
        val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = manager.getNetworkCapabilities(manager.activeNetwork)
        val vpn = caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
        RouteSample(vpn, caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true,
            caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true,
            when {
                vpn -> "VPN"
                caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true -> "Wi-Fi"
                caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true -> "Мобильная сеть"
                caps?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true -> "Ethernet"
                else -> "Нет данных"
            })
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
    var importOpen by remember { mutableStateOf(false) }
    var link by remember { mutableStateOf("") }
    var reveal by remember { mutableStateOf(false) }
    var elapsed by remember { mutableStateOf<Long?>(null) }
    var route by remember { mutableStateOf<RouteSample?>(null) }
    var pulse by remember { mutableStateOf<List<RouteSample>>(emptyList()) }
    var pulseOpen by rememberSaveable { mutableStateOf(false) }
    val running = state.isRunning
    val hasProfile = !state.selectedGuid.isNullOrEmpty()

    LaunchedEffect(running) {
        elapsed = null
        pulse = emptyList()
        route = null
        var sampleTick = 0
        while (true) {
            val now = SystemClock.elapsedRealtime()
            elapsed = if (running) withContext(Dispatchers.IO) {
                runCatching { File(context.noBackupFilesDir, SESSION_FILE).readText().trim().toLong() }
                    .getOrNull()?.takeIf { it > 0 && it <= now }?.let { (now - it) / 1000 }
            } else null
            if (sampleTick % 5 == 0) {
                val current = withContext(Dispatchers.IO) { routeSample(context) }
                route = current
                if (running) pulse = (pulse + current).takeLast(12)
            }
            sampleTick = (sampleTick + 1) % 5
            delay(1000)
        }
    }

    BackHandler(enabled = servers) { servers = false }
    if (servers) {
        Column(Modifier.fillMaxSize()) {
            Surface(color = colors.surfaceContainer) {
                Row(Modifier.fillMaxWidth().statusBarsPadding().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { servers = false }) { Text("‹  Главная") }
                    Text("Серверы", fontWeight = FontWeight.SemiBold)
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
                    TextButton(onClick = { onNavigate(MainDestination.Settings) }) { Text("Настройки") }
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
                    Text("Личный VPN  ·  2.0", color = colors.onSurfaceVariant, fontSize = 13.sp)
                }
                TextButton(onClick = { onNavigate(MainDestination.Settings) }) { Text("•••", fontSize = 22.sp) }
            }
            Spacer(Modifier.height(24.dp))
            Text(if (running) "VPN запущен" else "VPN отключён", fontSize = 28.sp, fontWeight = FontWeight.SemiBold,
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
                    if (running || hasProfile) onAction(MainAction.ToggleService) else importOpen = true
                }, modifier = Modifier.size(174.dp), shape = CircleShape,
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
                            Text("Локальная диагностика Android", fontSize = 12.sp, color = colors.onSurfaceVariant)
                        }
                        TextButton(onClick = { pulseOpen = !pulseOpen }) { Text(if (pulseOpen) "Свернуть" else "Что это?") }
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        repeat(12) { index ->
                            val sample = pulse.getOrNull(index - (12 - pulse.size))
                            val color = when {
                                sample == null -> colors.outlineVariant
                                sample.vpn && sample.validated -> accent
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
                        Text("Каждые 5 секунд фиксируется состояние сети приложения. Зелёный: Android видит VPN и доступ к интернету; янтарный: есть сетевой маршрут, но оба признака не подтверждены; красный: нет признака интернета. Серый: ещё нет измерения. Данные не отправляются нашим кодом на сервер и не доказывают отсутствие утечек. При исключении самого VPN-клиента его маршрут может отличаться от других приложений.",
                            fontSize = 13.sp, color = colors.onSurfaceVariant)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            ShieldCard("Сервер", if (hasProfile) "Профиль выбран" else "Добавьте VLESS или подписку", "Выбрать") { servers = true }
            Spacer(Modifier.height(8.dp))
            ShieldCard("Подписка", "Импорт VLESS или HTTPS", "Добавить") { importOpen = true }
            Spacer(Modifier.height(8.dp))
            ShieldCard("Проверка соединения", if (running) model.formatStatus(state.status) else "Доступно после запуска", "Тест", enabled = running) { onAction(MainAction.TestCurrentServer) }
            Spacer(Modifier.height(16.dp))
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
