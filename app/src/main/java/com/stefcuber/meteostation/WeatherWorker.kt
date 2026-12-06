package com.stefcuber.meteostation

import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.max

class WeatherWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val prefs = applicationContext.getSharedPreferences("meteostation", Context.MODE_PRIVATE)
        val lat = prefs.getString("lat", null) ?: return@withContext Result.success()
        val lon = prefs.getString("lon", null) ?: return@withContext Result.success()
        try {
            val url = URL("https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon&hourly=weather_code,wind_gusts_10m,precipitation,snowfall,cape,temperature_2m&forecast_days=1&timezone=auto")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 12000; readTimeout = 12000; requestMethod = "GET"
            }
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            conn.disconnect()
            val hourly = JSONObject(body).getJSONObject("hourly")
            val codes = hourly.getJSONArray("weather_code")
            val gusts = hourly.getJSONArray("wind_gusts_10m")
            val rain = hourly.getJSONArray("precipitation")
            val snow = hourly.getJSONArray("snowfall")
            val cape = hourly.getJSONArray("cape")
            val temps = hourly.getJSONArray("temperature_2m")
            val count = minOf(6, codes.length())
            var maxGust = 0.0; var maxRain = 0.0; var maxSnow = 0.0; var maxCape = 0.0
            var thunder = false; var minTemp = 99.0; var maxTemp = -99.0
            for (i in 0 until count) {
                val g = gusts.optDouble(i, 0.0); maxGust = max(maxGust, g)
                maxRain = max(maxRain, rain.optDouble(i, 0.0))
                maxSnow = max(maxSnow, snow.optDouble(i, 0.0))
                maxCape = max(maxCape, cape.optDouble(i, 0.0))
                val code = codes.optInt(i, 0)
                if (code in 95..99) thunder = true
                val t = temps.optDouble(i, 20.0); minTemp = kotlin.math.min(minTemp, t); maxTemp = max(maxTemp, t)
            }

            val alerts = mutableListOf<Pair<Int, String>>()
            if (thunder) alerts.add(3 to "Гроза в прогнозе на ближайшие часы. Найдите безопасное укрытие и следите за официальными предупреждениями.")
            if (maxGust >= 90) alerts.add(3 to "Прогнозируются экстремально сильные порывы ветра (до ${maxGust.toInt()} км/ч).")
            else if (maxGust >= 65) alerts.add(2 to "Ожидаются очень сильные порывы ветра (до ${maxGust.toInt()} км/ч).")
            if (maxRain >= 10) alerts.add(2 to "Прогнозируется очень интенсивный дождь.")
            if (maxSnow >= 3) alerts.add(2 to "Прогнозируется интенсивный снегопад.")
            if (maxTemp >= 38) alerts.add(2 to "Прогнозируется экстремальная жара.")
            if (minTemp <= -15) alerts.add(2 to "Прогнозируется сильный мороз.")
            // CAPE alone is not treated as a tornado warning: it cannot confirm a tornado.
            if (maxCape >= 1500 && thunder) alerts.add(2 to "Сильная атмосферная неустойчивость вместе с грозой: возможна опасная грозовая обстановка. Это не подтверждение торнадо.")

            if (alerts.isNotEmpty()) {
                val chosen = alerts.maxBy { it.first }
                val fingerprint = alerts.map { it.second }.sorted().joinToString("|")
                val previous = prefs.getString("last_alert_fingerprint", "")
                if (fingerprint != previous) {
                    val notification = NotificationCompat.Builder(applicationContext, "danger_weather")
                        .setSmallIcon(android.R.drawable.ic_dialog_alert)
                        .setContentTitle("MeteoStation: опасная погода")
                        .setContentText(chosen.second)
                        .setStyle(NotificationCompat.BigTextStyle().bigText(alerts.joinToString("\n") { "• ${it.second}" }))
                        .setPriority(NotificationCompat.PRIORITY_HIGH)
                        .setAutoCancel(true).build()
                    try { NotificationManagerCompat.from(applicationContext).notify(7001, notification) } catch (_: SecurityException) {}
                    prefs.edit().putString("last_alert_fingerprint", fingerprint).apply()
                }
            } else {
                prefs.edit().remove("last_alert_fingerprint").apply()
            }
            Result.success()
        } catch (_: Exception) {
            Result.retry()
        }
    }
}
