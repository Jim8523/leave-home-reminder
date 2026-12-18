package com.example.smart

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import com.example.smart.ui.theme.SmartTheme
import java.util.UUID

class MainActivity : ComponentActivity() {
    private var onLocationPermissionGranted: (() -> Unit)? = null

    private val foregroundLocationPermission = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        val granted = result[Manifest.permission.ACCESS_FINE_LOCATION] == true || result[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted) onLocationPermissionGranted?.invoke()
    }
    private val backgroundLocationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) HomeGeofence.register(this)
    }
    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ReminderStore.resetForToday(this)
        setContent {
            SmartTheme {
                ReminderApp(
                    onSetHome = { requestNotifications(); setHomeFromCurrentLocation() },
                    onEnableBackgroundLocation = { requestBackgroundLocation() },
                    onRequestNotifications = { requestNotifications() }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (ReminderStore.home(this) != null) HomeGeofence.register(this)
    }

    private fun setHomeFromCurrentLocation() {
        val fine = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!fine && !coarse) {
            onLocationPermissionGranted = { setHomeFromCurrentLocation() }
            foregroundLocationPermission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
            return
        }
        val client = LocationServices.getFusedLocationProviderClient(this)
        try {
            client.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, CancellationTokenSource().token)
                .addOnSuccessListener { location ->
                    if (location != null) {
                        ReminderStore.saveHome(this, location.latitude, location.longitude)
                        if (!HomeGeofence.register(this)) requestBackgroundLocation()
                    }
                }
        } catch (_: SecurityException) { }
    }

    private fun requestBackgroundLocation() {
        if (Build.VERSION.SDK_INT < 29) { HomeGeofence.register(this); return }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            HomeGeofence.register(this)
        } else if (Build.VERSION.SDK_INT == 29) {
            backgroundLocationPermission.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
        } else {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply { data = Uri.fromParts("package", packageName, null) })
        }
    }

    private fun requestNotifications() {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}

private val weekdayNames = listOf("日", "一", "二", "三", "四", "五", "六")

@Composable
private fun ReminderApp(
    onSetHome: () -> Unit,
    onEnableBackgroundLocation: () -> Unit,
    onRequestNotifications: () -> Unit
) {
    val context = LocalContext.current
    var reminders by remember { mutableStateOf(ReminderStore.getItems(context)) }
    var home by remember { mutableStateOf(ReminderStore.home(context)) }
    var radius by remember { mutableIntStateOf(ReminderStore.radius(context)) }
    var delay by remember { mutableIntStateOf(ReminderStore.delay(context)) }
    var editing by remember { mutableStateOf<Reminder?>(null) }
    var showAdd by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    val hasBackground = Build.VERSION.SDK_INT < 29 || ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED

    LaunchedEffect(Unit) {
        home = ReminderStore.home(context)
        if (home != null && hasBackground) HomeGeofence.register(context)
    }

    fun persist(updated: List<Reminder>) {
        reminders = updated
        ReminderStore.saveItems(context, updated)
    }

    Scaffold { inset ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(inset).padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Column(Modifier.padding(top = 18.dp, bottom = 4.dp)) {
                    Text("出门别忘", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                    Text("离开家时，提醒自己带上重要的东西。", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer), shape = RoundedCornerShape(24.dp)) {
                    Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Surface(modifier = Modifier.size(44.dp), shape = CircleShape, color = MaterialTheme.colorScheme.primary) {
                                Text("⌂", modifier = Modifier.padding(top = 4.dp), style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onPrimary)
                            }
                            Column(Modifier.weight(1f)) {
                                Text(if (home == null) "还没设置家" else "家已设置", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleMedium)
                                Text(home?.let { "${"%.4f".format(it.first)}, ${"%.4f".format(it.second)}" } ?: "用当前位置设定提醒地点", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        Button(onClick = { onSetHome(); status = "正在获取当前位置…" }, modifier = Modifier.fillMaxWidth()) {
                            Text(if (home == null) "使用当前位置设置家" else "更新家位置")
                        }
                        if (home != null && !hasBackground) {
                            Text("需要允许后台定位，离家时才能自动提醒。", style = MaterialTheme.typography.bodySmall)
                            OutlinedButton(onClick = onEnableBackgroundLocation, modifier = Modifier.fillMaxWidth()) { Text("开启后台定位") }
                        }
                    }
                }
            }
            item {
                Card(shape = RoundedCornerShape(20.dp)) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("离家范围", fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            Text("${radius} 米", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                        }
                        Slider(value = radius.toFloat(), onValueChange = { radius = it.toInt() }, valueRange = 100f..500f, steps = 7)
                        Text("离开这个范围后开始提醒。后台位置检测可能会有几分钟延迟。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = {
                                ReminderStore.setRadius(context, radius)
                                home = ReminderStore.home(context)
                                val ok = HomeGeofence.register(context)
                                status = if (ok) "离家范围已保存" else "请先设置家并开启后台定位"
                            }) { Text("保存范围") }
                            OutlinedButton(onClick = {
                                onRequestNotifications()
                                HomeGeofence.showNotification(context)
                                status = "已发送测试提醒"
                            }) { Text("测试提醒") }
                        }
                    }
                }
            }
            item {
                Card(shape = RoundedCornerShape(20.dp)) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("提醒等待时间", fontWeight = FontWeight.SemiBold)
                                Text("离开家附近后再提醒", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(1, 2, 3, 5).forEach { minutes ->
                                FilterChip(selected = delay == minutes, onClick = {
                                    delay = minutes
                                    ReminderStore.setDelay(context, minutes)
                                }, label = { Text("${minutes} 分钟") })
                            }
                        }
                    }
                }
            }
            item {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text("我的事项", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text("${reminders.size} 项", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Button(onClick = { editing = null; showAdd = true }) { Text("＋ 添加") }
                }
            }
            if (reminders.isEmpty()) {
                item {
                    Card(shape = RoundedCornerShape(20.dp)) {
                        Column(Modifier.fillMaxWidth().padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("还没有提醒事项", fontWeight = FontWeight.SemiBold)
                            Text("添加午饭、钥匙或其他出门要带的东西。", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            OutlinedButton(onClick = { editing = null; showAdd = true }) { Text("添加第一项") }
                        }
                    }
                }
            } else {
                items(reminders, key = { it.id }) { reminder ->
                    ReminderCard(
                        reminder = reminder,
                        onToggleDay = { day ->
                            val days = if (day in reminder.days) reminder.days - day else reminder.days + day
                            persist(reminders.map { if (it.id == reminder.id) it.copy(days = days) else it })
                        },
                        onEdit = { editing = reminder; showAdd = true },
                        onDelete = { persist(reminders.filterNot { it.id == reminder.id }) }
                    )
                }
            }
            item {
                Spacer(Modifier.height(4.dp))
                Text("事项只保存在这部手机上。启用离家提醒需要后台定位和通知权限。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 22.dp))
                status?.let { Text(it, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(bottom = 20.dp)) }
            }
        }
    }

    if (showAdd) {
        ReminderEditorDialog(
            initial = editing,
            onDismiss = { showAdd = false },
            onSave = { title, days ->
                val old = editing
                val updated = if (old == null) reminders + Reminder(UUID.randomUUID().toString(), title, days)
                else reminders.map { if (it.id == old.id) it.copy(title = title, days = days) else it }
                persist(updated)
                showAdd = false
            }
        )
    }
}

@Composable
private fun ReminderCard(reminder: Reminder, onToggleDay: (Int) -> Unit, onEdit: () -> Unit, onDelete: () -> Unit) {
    Card(shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 15.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(reminder.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                TextButton(onClick = onEdit) { Text("编辑") }
                TextButton(onClick = onDelete) { Text("删除") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                weekdayNames.forEachIndexed { index, label ->
                    FilterChip(selected = index in reminder.days, onClick = { onToggleDay(index) }, label = { Text(label) })
                }
            }
        }
    }
}

@Composable
private fun ReminderEditorDialog(initial: Reminder?, onDismiss: () -> Unit, onSave: (String, Set<Int>) -> Unit) {
    var title by remember(initial?.id) { mutableStateOf(initial?.title.orEmpty()) }
    var selectedDays by remember(initial?.id) { mutableStateOf(initial?.days ?: (0..6).toSet()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "添加提醒事项" else "编辑提醒事项") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("事项名称") }, singleLine = true)
                Text("提醒日期", fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    weekdayNames.forEachIndexed { index, label ->
                        FilterChip(selected = index in selectedDays, onClick = {
                            selectedDays = if (index in selectedDays) selectedDays - index else selectedDays + index
                        }, label = { Text(label) })
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { if (title.isNotBlank() && selectedDays.isNotEmpty()) onSave(title.trim(), selectedDays) }) { Text("保存") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}
