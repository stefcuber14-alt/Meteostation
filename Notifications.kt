package com.stefcuber.meteostation

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build

fun MainActivity.createNotificationChannel() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        val channel = NotificationChannel(
            "danger_weather", "Опасная погода", NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Предупреждения MeteoStation об опасных погодных условиях"
            enableVibration(true)
        }
        getSystemService(Context.NOTIFICATION_SERVICE).let {
            (it as NotificationManager).createNotificationChannel(channel)
        }
    }
}
