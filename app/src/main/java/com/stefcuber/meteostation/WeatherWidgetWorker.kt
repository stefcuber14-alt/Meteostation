package com.stefcuber.meteostation

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

class WeatherWidgetWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val prefs = applicationContext.getSharedPreferences("meteostation", Context.MODE_PRIVATE)
        val lat = prefs.getString("lat", null) ?: return@withContext Result.success()
        val lon = prefs.getString("lon", null) ?: return@withContext Result.success()
        try {
            val address = "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
                "&current=temperature_2m,relative_humidity_2m,wind_speed_10m,weather_code" +
                "&daily=temperature_2m_max,temperature_2m_min,sunrise,sunset&forecast_days=1&timezone=auto"
            val connection = (URL(address).openConnection() as HttpURLConnection).apply {
                connectTimeout = 12000
                readTimeout = 12000
                requestMethod = "GET"
            }
            val body = try {
                connection.inputStream.bufferedReader().use { it.readText() }
            } finally {
                connection.disconnect()
            }
            val json = JSONObject(body)
            val current = json.getJSONObject("current")
            val daily = json.getJSONObject("daily")
            val temp = current.getDouble("temperature_2m")
            val humidity = current.getInt("relative_humidity_2m")
            val wind = current.getDouble("wind_speed_10m")
            val code = current.getInt("weather_code")
            val max = daily.getJSONArray("temperature_2m_max").optDouble(0, temp)
            val min = daily.getJSONArray("temperature_2m_min").optDouble(0, temp)
            val sunrise = daily.getJSONArray("sunrise").optString(0, "")
            val sunset = daily.getJSONArray("sunset").optString(0, "")
            prefs.edit()
                .putString("widget_temp", temp.toString())
                .putString("widget_humidity", humidity.toString())
                .putString("widget_wind", wind.toString())
                .putString("widget_code", code.toString())
                .putString("widget_min", min.toString())
                .putString("widget_max", max.toString())
                .putString("widget_sunrise", sunrise)
                .putString("widget_sunset", sunset)
                .putLong("widget_updated", System.currentTimeMillis())
                .apply()
            WeatherWidgetProvider.updateAll(applicationContext)
            Result.success()
        } catch (_: Exception) {
            Result.retry()
        }
    }
}
