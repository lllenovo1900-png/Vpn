package com.v2ray.ang.ui.mobile.main

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.v2ray.ang.ui.mobile.main.component.MainDestination
import com.v2ray.ang.ui.mobile.main.component.MainScreen
import com.v2ray.ang.vm.MainViewModel

private val Night = Color(0xFF101511)
private val Panel = Color(0xFF1C251F)
private val Mint = Color(0xFF9EF7B2)
private val Muted = Color(0xFFB6C5B9)

@Composable
fun ShieldHome(model: MainViewModel, onAction: (MainAction) -> Unit, onNavigate: (MainDestination) -> Unit) {
    val state by model.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var servers by rememberSaveable { mutableStateOf(false) }
    var importOpen by remember { mutableStateOf(false) }
    var link by remember { mutableStateOf("") }
    val running = state.isRunning
    val hasProfile = !state.selectedGuid.isNullOrEmpty()
    BackHandler(enabled = servers) { servers = false }
    if (servers) {
        Column(Modifier.fillMaxSize()) {
            Surface(color = Panel) {
                Row(Modifier.fillMaxWidth().statusBarsPadding().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { servers = false }) { Text("‹  Главная", color = Mint) }
                    Text("Серверы", color = Color.White, fontWeight = FontWeight.SemiBold)
                }
            }
            Box(Modifier.weight(1f)) { MainScreen(model, onAction, onNavigate) }
        }
        return
    }
    MaterialTheme(colorScheme = darkColorScheme(primary = Mint, onPrimary = Night, background = Night,
        surface = Panel, onSurface = Color.White, onBackground = Color.White, secondary = Muted, onSurfaceVariant = Muted)) {
        Scaffold(containerColor = Night, bottomBar = {
            Surface(color = Panel, shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)) {
                Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(vertical = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                    TextButton(onClick = {}) { Text("Главная", color = Mint) }
                    TextButton(onClick = { servers = true }) { Text("Серверы", color = Muted) }
                    TextButton(onClick = { onNavigate(MainDestination.Settings) }) { Text("Настройки", color = Muted) }
                }
            }
        }) { padding ->
            Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Surface(color = Mint, shape = RoundedCornerShape(15.dp), modifier = Modifier.size(44.dp)) {
                        Box(contentAlignment = Alignment.Center) { Text("S", color = Night, fontSize = 25.sp, fontWeight = FontWeight.Bold) }
                    }
                    Column(Modifier.padding(start = 12.dp).weight(1f)) {
                        Text("Pixel Shield", fontSize = 25.sp, fontWeight = FontWeight.Bold)
                        Text("Личный VPN", color = Muted, fontSize = 13.sp)
                    }
                    TextButton(onClick = { onNavigate(MainDestination.Settings) }) { Text("•••", fontSize = 22.sp) }
                }
                Spacer(Modifier.height(28.dp))
                Text(if (running) "Сервис запущен" else "VPN отключён", fontSize = 28.sp, fontWeight = FontWeight.SemiBold, color = if (running) Mint else Color.White)
                Text(if (running) "Проверьте соединение ниже" else "Подключитесь к своему серверу", color = Muted, textAlign = TextAlign.Center)
                Spacer(Modifier.height(24.dp))
                Box(Modifier.size(210.dp).background(Brush.radialGradient(listOf(if (running) Mint.copy(alpha = .30f) else Muted.copy(alpha = .15f), Night)), CircleShape)
                    .border(1.dp, if (running) Mint.copy(alpha = .65f) else Muted.copy(alpha = .3f), CircleShape), contentAlignment = Alignment.Center) {
                    Button(onClick = { if (running || hasProfile) onAction(MainAction.ToggleService) else importOpen = true },
                        modifier = Modifier.size(160.dp), shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(containerColor = if (running) Mint else Panel, contentColor = if (running) Night else Mint)) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("⏻", fontSize = 64.sp, lineHeight = 68.sp)
                            Text(if (running) "Отключить" else "Включить", fontSize = 14.sp)
                        }
                    }
                }
                Spacer(Modifier.height(24.dp))
                ShieldCard("Сервер", if (hasProfile) "Профиль выбран" else "Добавьте VLESS или подписку", "Выбрать") { servers = true }
                Spacer(Modifier.height(10.dp))
                ShieldCard("Подписка", "Импортируйте свою личную ссылку", "Добавить") { importOpen = true }
                Spacer(Modifier.height(10.dp))
                ShieldCard("Проверка соединения", if (running) model.formatStatus(state.status) else "Доступно после запуска", "Тест", enabled = running) { onAction(MainAction.TestCurrentServer) }
                Spacer(Modifier.height(10.dp))
                ShieldCard("Постоянный VPN", "Системные настройки и блокировка без VPN", "Android") { context.startActivity(Intent(Settings.ACTION_VPN_SETTINGS)) }
                Spacer(Modifier.height(10.dp))
                ShieldCard("Исключения", "Выберите приложения для туннелирования", "Открыть") { onNavigate(MainDestination.PerAppProxy) }
                Spacer(Modifier.height(16.dp))
                Text("Независимый клиент на базе v2rayNG / Xray", color = Muted, fontSize = 12.sp, textAlign = TextAlign.Center)
            }
        }
        if (importOpen) {
            AlertDialog(onDismissRequest = { importOpen = false; link = "" }, title = { Text("Добавить подписку") },
                text = { Column {
                    Text("Вставьте VLESS-ссылку или HTTPS-адрес подписки. Не публикуйте его.")
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(value = link, onValueChange = { link = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Ссылка") }, maxLines = 4)
                } },
                confirmButton = { TextButton(enabled = link.trim().let { it.startsWith("vless://") || it.startsWith("https://") }, onClick = {
                    val value = link.trim()
                    link = ""
                    importOpen = false
                    onAction(MainAction.ImportBatchConfig(value))
                    servers = true
                }) { Text("Импорт") } },
                dismissButton = { TextButton(onClick = { importOpen = false; link = "" }) { Text("Отмена") } })
        }
    }
}

@Composable
private fun ShieldCard(title: String, subtitle: String, action: String, enabled: Boolean = true, onClick: () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, color = Color.White)
                Spacer(Modifier.height(4.dp))
                Text(subtitle, fontSize = 13.sp, color = Muted)
            }
            TextButton(onClick = onClick, enabled = enabled) { Text(action) }
        }
    }
}
