package com.example.upkeep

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
import androidx.core.content.ContextCompat
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit

object ReminderScheduler {
    const val CHANNEL_ID = "upkeep_reminders"

    fun createChannel(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Upkeep Reminders",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Alerts for upcoming and due maintenance reminders"
        }
        manager.createNotificationChannel(channel)
    }

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun scheduleDailyCheck(context: Context, hour: Int, minute: Int) {
        createChannel(context)
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, ReminderReceiver::class.java)
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            1001,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val now = LocalDateTime.now()
        var nextRun = LocalDateTime.of(LocalDate.now(), LocalTime.of(hour, minute))
        if (!nextRun.isAfter(now)) {
            nextRun = nextRun.plusDays(1)
        }
        val triggerMillis = nextRun.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

        alarmManager.setAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP,
            triggerMillis,
            pendingIntent
        )
    }

    fun checkAndNotify(context: Context) {
        if (!hasNotificationPermission(context)) return
        createChannel(context)

        val data = MaintenanceStorage.load(context)
        val assetMap = data.assets.associateBy { it.id }
        val today = LocalDate.now()
        val todayIso = today.toString()
        var updated = false

        val updatedTasks = data.tasks.map { task ->
            if (!task.notifyEnabled || task.lastNotifiedIso == todayIso) {
                task
            } else {
                val dueDate = runCatching { LocalDate.parse(task.nextDueIso) }.getOrNull()
                if (dueDate == null) {
                    task
                } else {
                    val daysLeft = ChronoUnit.DAYS.between(today, dueDate).toInt()
                    val shouldNotify = when {
                        daysLeft == task.notifyDaysBefore -> true
                        daysLeft == 0 -> true
                        daysLeft == -1 -> true
                        else -> false
                    }
                    if (shouldNotify) {
                        val assetName = assetMap[task.assetId]?.name ?: "Profile"
                        val title = when {
                            daysLeft < 0 -> "Overdue: " + task.title
                            daysLeft == 0 -> "Due Today: " + task.title
                            daysLeft == 1 -> "Due Tomorrow: " + task.title
                            else -> "Upcoming in " + daysLeft + " days: " + task.title
                        }
                        val body = assetName + " • Scheduled for " + DateHelper.formatDisplay(task.nextDueIso)
                        showNotification(context, task.id.hashCode(), title, body)
                        updated = true
                        task.copy(lastNotifiedIso = todayIso)
                    } else {
                        task
                    }
                }
            }
        }

        if (updated) {
            MaintenanceStorage.save(context, data.copy(tasks = updatedTasks))
        }
    }

    fun sendTestNotification(context: Context) {
        if (!hasNotificationPermission(context)) return
        createChannel(context)
        showNotification(
            context,
            99999,
            "Upkeep Notifications Active",
            "Your reminder alerts are working and ready!"
        )
    }

    private fun showNotification(context: Context, notificationId: Int, title: String, body: String) {
        val launchIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentIntent = PendingIntent.getActivity(
            context,
            notificationId,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle(title)
            .setContentText(body)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(contentIntent)
            .setAutoCancel(true)
            .build()

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(notificationId, notification)
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val data = MaintenanceStorage.load(context)
        if (intent?.action != Intent.ACTION_BOOT_COMPLETED) {
            ReminderScheduler.checkAndNotify(context)
        }
        ReminderScheduler.scheduleDailyCheck(context, data.notifyHour, data.notifyMinute)
    }
}
