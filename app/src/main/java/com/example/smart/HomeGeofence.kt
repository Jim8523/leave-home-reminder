package com.example.smart

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingRequest
import com.google.android.gms.location.LocationServices

object HomeGeofence {
    private const val ID = "home"
    private const val CHANNEL_ID = "leaving_home"

    fun register(context: Context): Boolean {
        val home = ReminderStore.home(context) ?: return false
        val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val background = Build.VERSION.SDK_INT < 29 || ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED
        if ((!fine && !coarse) || !background) return false

        val geofence = Geofence.Builder()
            .setRequestId(ID)
            .setCircularRegion(home.first, home.second, ReminderStore.radius(context).toFloat())
            .setTransitionTypes(Geofence.GEOFENCE_TRANSITION_EXIT or Geofence.GEOFENCE_TRANSITION_ENTER)
            .setExpirationDuration(Geofence.NEVER_EXPIRE)
            .build()
        val request = GeofencingRequest.Builder()
            .setInitialTrigger(0)
            .addGeofence(geofence)
            .build()
        return try {
            LocationServices.getGeofencingClient(context).addGeofences(request, geofencePendingIntent(context))
                .addOnSuccessListener { }
                .addOnFailureListener { }
            true
        } catch (_: SecurityException) { false }
    }

    fun remove(context: Context) {
        try { LocationServices.getGeofencingClient(context).removeGeofences(geofencePendingIntent(context)) } catch (_: Exception) { }
    }

    private fun geofencePendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, LeaveHomeReceiver::class.java).setAction(ACTION_GEOFENCE)
        return PendingIntent.getBroadcast(context, 701, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    fun scheduleNotification(context: Context, minutes: Int) {
        val intent = Intent(context, LeaveHomeReceiver::class.java).setAction(ACTION_NOTIFY)
        val pending = PendingIntent.getBroadcast(context, 702, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val alarm = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + minutes.coerceAtLeast(1) * 60_000L, pending)
    }

    fun cancelScheduledNotification(context: Context) {
        val intent = Intent(context, LeaveHomeReceiver::class.java).setAction(ACTION_NOTIFY)
        val pending = PendingIntent.getBroadcast(context, 702, intent, PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE) ?: return
        (context.getSystemService(Context.ALARM_SERVICE) as AlarmManager).cancel(pending)
        pending.cancel()
    }

    fun showNotification(context: Context) {
        val items = ReminderStore.todaysItems(context)
        if (items.isEmpty()) return
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(NotificationChannel(CHANNEL_ID, "离家提醒", NotificationManager.IMPORTANCE_HIGH))
        }
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("出门清单")
            .setContentText(items.joinToString("、") { it.title })
            .setStyle(NotificationCompat.InboxStyle().also { style -> items.forEach { style.addLine("• ${it.title}") } })
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setOnlyAlertOnce(false)

        items.take(3).forEachIndexed { index, item ->
            val actionIntent = Intent(context, LeaveHomeReceiver::class.java)
                .setAction(ACTION_COMPLETE)
                .putExtra(EXTRA_ITEM_ID, item.id)
            val actionPending = PendingIntent.getBroadcast(context, 800 + index, actionIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            builder.addAction(android.R.drawable.checkbox_on_background, "已带：${item.title.take(8)}", actionPending)
        }
        val snoozeIntent = Intent(context, LeaveHomeReceiver::class.java).setAction(ACTION_SNOOZE)
        val snoozePending = PendingIntent.getBroadcast(context, 704, snoozeIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        builder.addAction(android.R.drawable.ic_lock_idle_alarm, "10 分钟后提醒", snoozePending)
        val skipIntent = Intent(context, LeaveHomeReceiver::class.java).setAction(ACTION_SKIP_ALL)
        val skipPending = PendingIntent.getBroadcast(context, 705, skipIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        builder.addAction(android.R.drawable.ic_menu_close_clear_cancel, "跳过今天", skipPending)
        NotificationManagerCompat.from(context).notify(41, builder.build())
    }

    const val ACTION_GEOFENCE = "com.example.smart.GEOFENCE"
    const val ACTION_NOTIFY = "com.example.smart.NOTIFY"
    const val ACTION_COMPLETE = "com.example.smart.COMPLETE"
    const val ACTION_SNOOZE = "com.example.smart.SNOOZE"
    const val ACTION_SKIP_ALL = "com.example.smart.SKIP_ALL"
    const val EXTRA_ITEM_ID = "item_id"
}

class LeaveHomeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            HomeGeofence.ACTION_GEOFENCE -> {
                val event = com.google.android.gms.location.GeofencingEvent.fromIntent(intent) ?: return
                if (event.hasError()) return
                when (event.geofenceTransition) {
                    Geofence.GEOFENCE_TRANSITION_EXIT -> HomeGeofence.scheduleNotification(context, ReminderStore.delay(context))
                    Geofence.GEOFENCE_TRANSITION_ENTER -> HomeGeofence.cancelScheduledNotification(context)
                }
            }
            HomeGeofence.ACTION_NOTIFY -> HomeGeofence.showNotification(context)
            HomeGeofence.ACTION_COMPLETE -> {
                intent.getStringExtra(HomeGeofence.EXTRA_ITEM_ID)?.let { ReminderStore.complete(context, it) }
                HomeGeofence.showNotification(context)
            }
            HomeGeofence.ACTION_SNOOZE -> HomeGeofence.scheduleNotification(context, 10)
            HomeGeofence.ACTION_SKIP_ALL -> ReminderStore.completeToday(context)
        }
    }
}
