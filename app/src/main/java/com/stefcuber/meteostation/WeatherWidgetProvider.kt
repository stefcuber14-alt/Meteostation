package com.stefcuber.meteostation

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

class WeatherWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        ids.forEach { updateOne(context, manager, it) }
        requestRefresh(context)
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) {
        updateOne(context, manager, id)
    }

    companion object {
        fun requestRefresh(context: Context) {
            val constraints = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
            val request = OneTimeWorkRequestBuilder<WeatherWidgetWorker>().setConstraints(constraints).build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                "meteostation-widget-refresh", ExistingWorkPolicy.REPLACE, request
            )
        }

        fun updateAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, WeatherWidgetProvider::class.java))
            ids.forEach { updateOne(context, manager, it) }
        }

        private fun updateOne(context: Context, manager: AppWidgetManager, id: Int) {
            val options = manager.getAppWidgetOptions(id)
            val width = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
            val height = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)
            val layout = when {
                width >= 250 && height >= 175 -> R.layout.widget_extra_large
                width >= 175 && height >= 115 -> R.layout.widget_large
                width >= 125 || height >= 85 -> R.layout.widget_medium
                else -> R.layout.widget_compact
            }
            val views = RemoteViews(context.packageName, layout)
            val prefs = context.getSharedPreferences("meteostation", Context.MODE_PRIVATE)
            val city = prefs.getString("widget_city", "MeteoStation") ?: "MeteoStation"
            val language = prefs.getString("widget_language", "ru") ?: "ru"
            val temp = prefs.getString("widget_temp", null)?.toDoubleOrNull()
            val code = prefs.getString("widget_code", "0")?.toIntOrNull() ?: 0

            views.setTextViewText(R.id.widget_city, city)
            views.setTextViewText(R.id.widget_temp, temp?.let { "${it.roundToInt()}°" } ?: "--°")
            views.setTextViewText(R.id.widget_icon, weatherIcon(code))
            views.setTextViewText(R.id.widget_condition, conditionText(code, language))
            views.setTextViewText(R.id.widget_humidity, "💧 ${prefs.getString("widget_humidity", "--")}%")
            val wind = prefs.getString("widget_wind", null)?.toDoubleOrNull()?.roundToInt()?.toString() ?: "--"
            views.setTextViewText(R.id.widget_wind, "↗ $wind km/h")

            val min = prefs.getString("widget_min", null)?.toDoubleOrNull()?.roundToInt()
            val max = prefs.getString("widget_max", null)?.toDoubleOrNull()?.roundToInt()
            views.setTextViewText(R.id.widget_range, if (min != null && max != null) "$min° / $max°" else "")
            views.setTextViewText(R.id.widget_sunrise, "☀ " + timeOnly(prefs.getString("widget_sunrise", "")))
            views.setTextViewText(R.id.widget_sunset, "☾ " + timeOnly(prefs.getString("widget_sunset", "")))

            val updated = prefs.getLong("widget_updated", 0L)
            val updatedText = if (updated > 0) SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(updated)) else ""
            val openLabel = when (language) {
                "de" -> "App öffnen"
                "en" -> "Open app"
                else -> "Открой приложение"
            }
            views.setTextViewText(R.id.widget_updated, if (updatedText.isNotEmpty()) "Updated $updatedText" else openLabel)

            views.setViewVisibility(R.id.widget_condition, if (layout == R.layout.widget_compact) View.GONE else View.VISIBLE)
            views.setViewVisibility(R.id.widget_humidity, if (layout == R.layout.widget_compact) View.GONE else View.VISIBLE)
            views.setViewVisibility(R.id.widget_wind, if (layout == R.layout.widget_compact) View.GONE else View.VISIBLE)
            val detailed = layout == R.layout.widget_large || layout == R.layout.widget_extra_large
            views.setViewVisibility(R.id.widget_range, if (detailed) View.VISIBLE else View.GONE)
            views.setViewVisibility(R.id.widget_sunrise, if (detailed) View.VISIBLE else View.GONE)
            views.setViewVisibility(R.id.widget_sunset, if (detailed) View.VISIBLE else View.GONE)
            views.setViewVisibility(R.id.widget_updated, if (layout == R.layout.widget_extra_large) View.VISIBLE else View.GONE)

            val launchIntent = context.packageManager.getLaunchIntentForPackage(context.packageName)
            if (launchIntent != null) {
                val pending = PendingIntent.getActivity(
                    context, 0, launchIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                views.setOnClickPendingIntent(R.id.widget_root, pending)
            }
            manager.updateAppWidget(id, views)
        }

        private fun timeOnly(value: String?): String {
            if (value.isNullOrBlank()) return "--:--"
            return value.substringAfter('T', value).take(5)
        }

        private fun weatherIcon(code: Int): String = when (code) {
            0 -> "☀"
            1, 2 -> "🌤"
            3 -> "☁"
            45, 48 -> "🌫"
            in 51..67, in 80..82 -> "🌧"
            in 71..77, 85, 86 -> "❄"
            in 95..99 -> "⛈"
            else -> "☁"
        }

        private fun conditionText(code: Int, language: String): String {
            val index = when (code) {
                0 -> 0
                1, 2 -> 1
                3 -> 2
                45, 48 -> 3
                in 51..67, in 80..82 -> 4
                in 71..77, 85, 86 -> 5
                in 95..99 -> 6
                else -> 2
            }
            val labels = when (language) {
                "de" -> listOf("Klar", "Teilweise bewölkt", "Bewölkt", "Nebel", "Regen", "Schnee", "Gewitter")
                "en" -> listOf("Clear", "Partly cloudy", "Cloudy", "Fog", "Rain", "Snow", "Thunderstorm")
                else -> listOf("Ясно", "Переменная облачность", "Облачно", "Туман", "Дождь", "Снег", "Гроза")
            }
            return labels[index]
        }
    }
}
