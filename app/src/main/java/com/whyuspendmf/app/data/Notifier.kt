package com.whyuspendmf.app.data

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.whyuspendmf.app.MainActivity
import com.whyuspendmf.app.R

/** Local notifications. On the lock screen they only say "New WhyUSpendMF alert". */
object Notifier {
    private const val CHANNEL = "alerts"

    fun createChannel(context: Context) {
        val ch = NotificationChannel(CHANNEL, "Money alerts", NotificationManager.IMPORTANCE_DEFAULT)
        ch.description = "Card due dates, low balance, large charges, broken connections"
        ch.lockscreenVisibility = NotificationCompat.VISIBILITY_PRIVATE
        context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(ch)
    }

    @SuppressLint("MissingPermission")
    fun post(context: Context, alerts: List<NewAlert>) {
        if (alerts.isEmpty()) return
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val publicVersion = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_bell).setContentTitle("WhyUSpendMF").setContentText("New money alert").build()
        val nm = NotificationManagerCompat.from(context)
        alerts.take(5).forEachIndexed { i, a ->
            val n = NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_bell)
                .setContentTitle(title(a.kind))
                .setContentText(a.message)
                .setStyle(NotificationCompat.BigTextStyle().bigText(a.message))
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setPublicVersion(publicVersion)
                .setContentIntent(open)
                .setAutoCancel(true)
                .build()
            nm.notify(1000 + (a.message.hashCode() and 0xffff) + i, n)
        }
    }

    private fun title(kind: String) = when (kind) {
        "card_due" -> "Card payment due"
        "low_balance" -> "Low checking balance"
        "large_charge" -> "Large charge"
        "relink" -> "Reconnect a bank"
        else -> "WhyUSpendMF"
    }
}
