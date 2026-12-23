package com.stefcuber.meteostation

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

class MainActivity : Activity() {
    private lateinit var web: WebView
    private val requestCode = 41

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        createNotificationChannel()
        scheduleWeatherChecks()

        web = WebView(this)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.settings.setGeolocationEnabled(true)
        web.webViewClient = WebViewClient()
        web.webChromeClient = object : WebChromeClient() {
            override fun onGeolocationPermissionsShowPrompt(
                origin: String?, callback: android.webkit.GeolocationPermissions.Callback?
            ) {
                callback?.invoke(origin, hasLocationPermission(), false)
            }
        }
        web.addJavascriptInterface(AppBridge(this), "AndroidApp")
        setContentView(web)
        web.loadUrl("file:///android_asset/index.html")

        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 42)
        }
    }

    private fun hasLocationPermission() =
        ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
        ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun scheduleWeatherChecks() {
        val constraints = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
        val request = PeriodicWorkRequestBuilder<WeatherWorker>(15, TimeUnit.MINUTES)
            .setConstraints(constraints).build()
        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            "meteostation-weather-monitor", ExistingPeriodicWorkPolicy.UPDATE, request
        )
        val widgetRequest = PeriodicWorkRequestBuilder<WeatherWidgetWorker>(30, TimeUnit.MINUTES)
            .setConstraints(constraints).build()
        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            "meteostation-widget-refresh-periodic", ExistingPeriodicWorkPolicy.UPDATE, widgetRequest
        )
    }

    fun requestDeviceLocation() {
        val fine = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!fine && !coarse) {
            ActivityCompat.requestPermissions(this, arrayOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION
            ), requestCode)
            return
        }
        readLastLocation()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == this.requestCode) readLastLocation()
    }

    private fun readLastLocation() {
        try {
            val lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
            val providers = listOf(LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER)
            var best: Location? = null
            for (provider in providers) {
                if (lm.isProviderEnabled(provider)) {
                    @Suppress("MissingPermission")
                    val loc = lm.getLastKnownLocation(provider)
                    if (loc != null && (best == null || loc.time > best!!.time)) best = loc
                }
            }
            if (best != null) {
                getSharedPreferences("meteostation", MODE_PRIVATE).edit()
                    .putString("lat", best!!.latitude.toString())
                    .putString("lon", best!!.longitude.toString()).apply()
                web.post {
                    web.evaluateJavascript("setNativeLocation(${best!!.latitude},${best!!.longitude})", null)
                }
            } else {
                web.post { web.evaluateJavascript("showLocationMessage('Не удалось получить последнее местоположение. Включите геолокацию и попробуйте ещё раз.')", null) }
            }
        } catch (_: Exception) {
            web.post { web.evaluateJavascript("showLocationMessage('Не удалось получить местоположение.')", null) }
        }
    }

    class AppBridge(private val activity: MainActivity) {
        @JavascriptInterface fun requestLocation() { activity.runOnUiThread { activity.requestDeviceLocation() } }

        @JavascriptInterface
        fun updateWeatherLocation(lat: Double, lon: Double, city: String, language: String) {
            activity.getSharedPreferences("meteostation", Context.MODE_PRIVATE).edit()
                .putString("lat", lat.toString())
                .putString("lon", lon.toString())
                .putString("widget_city", city)
                .putString("widget_language", language)
                .apply()
            WeatherWidgetProvider.requestRefresh(activity)
        }
    }
}
