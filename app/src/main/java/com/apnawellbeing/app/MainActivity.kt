package com.apnawellbeing.app

import android.Manifest
import android.annotation.SuppressLint
import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Geocoder
import android.os.Build
import android.os.Bundle
import android.os.Looper
import android.os.Process
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.app.ActivityCompat
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

class MainActivity : AppCompatActivity(), SensorEventListener {

    private lateinit var sensorManager: SensorManager
    private var stepSensor: Sensor? = null
    private lateinit var fusedLocationClient: FusedLocationProviderClient

    private lateinit var tvDateSubtitle: TextView
    private lateinit var btnDarkMode: Button
    private lateinit var tvSteps: TextView
    private lateinit var tvStepSubtitle: TextView
    private lateinit var llWeeklyChart: LinearLayout
    private lateinit var mapView: MapView
    private lateinit var tvLocationCity: TextView
    private lateinit var tvLocationFull: TextView
    private lateinit var tvLocationTime: TextView
    private lateinit var tvRouteDetails: TextView
    private lateinit var btnToggleRoute: Button
    private lateinit var tvTotalScreenTime: TextView
    private lateinit var btnUsageAccess: Button
    private lateinit var llUsageList: LinearLayout
    private lateinit var tvParentalStatus: TextView

    private var isTrackingRoute = false
    private val routePoints = mutableListOf<GeoPoint>()
    private var routeLine: Polyline? = null
    private var currentMarker: Marker? = null
    private var routeStartTime = ""
    private var routeStartPlace = ""
    private var lastPlaceName = "Unknown"

    private val locationCallback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            val loc = result.lastLocation ?: return
            val pt = GeoPoint(loc.latitude, loc.longitude)
            updateMapMarker(pt)
            if (isTrackingRoute) {
                routePoints.add(pt)
                drawRouteLine()
                val timeNow = SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date())
                tvRouteDetails.text = "Recording Route...\nStart: $routeStartTime ($routeStartPlace)\nLast update: $timeNow | Points: ${routePoints.size}"
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val prefs = getSharedPreferences("apna_prefs", Context.MODE_PRIVATE)
        val isDark = prefs.getBoolean("dark_mode", false)
        AppCompatDelegate.setDefaultNightMode(
            if (isDark) AppCompatDelegate.MODE_NIGHT_YES else AppCompatDelegate.MODE_NIGHT_NO
        )

        super.onCreate(savedInstanceState)
        Configuration.getInstance().userAgentValue = packageName
        setContentView(R.layout.activity_main)

        tvDateSubtitle = findViewById(R.id.tvDateSubtitle)
        btnDarkMode = findViewById(R.id.btnDarkMode)
        tvSteps = findViewById(R.id.tvSteps)
        tvStepSubtitle = findViewById(R.id.tvStepSubtitle)
        llWeeklyChart = findViewById(R.id.llWeeklyChart)
        mapView = findViewById(R.id.mapView)
        tvLocationCity = findViewById(R.id.tvLocationCity)
        tvLocationFull = findViewById(R.id.tvLocationFull)
        tvLocationTime = findViewById(R.id.tvLocationTime)
        tvRouteDetails = findViewById(R.id.tvRouteDetails)
        btnToggleRoute = findViewById(R.id.btnToggleRoute)
        tvTotalScreenTime = findViewById(R.id.tvTotalScreenTime)
        btnUsageAccess = findViewById(R.id.btnUsageAccess)
        llUsageList = findViewById(R.id.llUsageList)
        tvParentalStatus = findViewById(R.id.tvParentalStatus)

        btnDarkMode.text = if (isDark) "Light" else "Dark"
        btnDarkMode.setOnClickListener {
            val newDark = !prefs.getBoolean("dark_mode", false)
            prefs.edit().putBoolean("dark_mode", newDark).apply()
            AppCompatDelegate.setDefaultNightMode(
                if (newDark) AppCompatDelegate.MODE_NIGHT_YES else AppCompatDelegate.MODE_NIGHT_NO
            )
        }

        tvDateSubtitle.text = SimpleDateFormat("EEEE, d MMM yyyy", Locale.getDefault()).format(Date())

        // Setup OpenStreetMap
        mapView.setTileSource(TileSourceFactory.MAPNIK)
        mapView.setMultiTouchControls(true)
        mapView.controller.setZoom(15.0)

        sensorManager = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        stepSensor = sensorManager.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)
        if (stepSensor == null) {
            tvSteps.text = "N/A"
            tvStepSubtitle.text = "Step sensor is device mein available nahi hai"
        }

        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)
        requestRuntimePermissions()

        findViewById<Button>(R.id.btnRefreshAll).setOnClickListener {
            fetchFreshLocation()
            if (hasUsageStatsPermission()) {
                loadUsageStatsWithIcons()
                loadWeeklyChart()
            }
            Toast.makeText(this, "Data refreshed", Toast.LENGTH_SHORT).show()
        }

        findViewById<Button>(R.id.btnRefreshLocation).setOnClickListener {
            fetchFreshLocation()
        }

        btnToggleRoute.setOnClickListener {
            if (!isTrackingRoute) startRouteTracking() else stopRouteTracking()
        }

        btnUsageAccess.setOnClickListener {
            if (!hasUsageStatsPermission()) {
                startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
                Toast.makeText(this, "ApnaWellbeing ko Usage Access allow karein", Toast.LENGTH_LONG).show()
            } else {
                loadUsageStatsWithIcons()
                loadWeeklyChart()
            }
        }

        findViewById<Button>(R.id.btnUnlock).setOnClickListener {
            val pin = findViewById<EditText>(R.id.etPin).text.toString()
            if (pin == "1234") {
                tvParentalStatus.text = "Unlocked (Ready for Firebase)"
                tvParentalStatus.setTextColor(Color.parseColor("#16A34A"))
            } else {
                tvParentalStatus.text = "Wrong PIN"
                tvParentalStatus.setTextColor(Color.parseColor("#DC2626"))
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun startRouteTracking() {
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
            != PackageManager.PERMISSION_GRANTED
        ) {
            requestRuntimePermissions()
            return
        }
        isTrackingRoute = true
        routePoints.clear()
        routeStartTime = SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date())
        routeStartPlace = lastPlaceName
        btnToggleRoute.text = "Stop Route"
        tvRouteDetails.text = "Route Started at $routeStartTime\nStart: $routeStartPlace"

        val req = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 5000L)
            .setMinUpdateDistanceMeters(5f)
            .build()
        fusedLocationClient.requestLocationUpdates(req, locationCallback, Looper.getMainLooper())
    }

    private fun stopRouteTracking() {
        isTrackingRoute = false
        fusedLocationClient.removeLocationUpdates(locationCallback)
        val endTime = SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date())
        btnToggleRoute.text = "Start Route"
        tvRouteDetails.text = "Route Completed\nStart: $routeStartTime ($routeStartPlace)\nEnd: $endTime ($lastPlaceName)\nTotal Points: ${routePoints.size}"
    }

    private fun updateMapMarker(pt: GeoPoint) {
        mapView.controller.animateTo(pt)
        if (currentMarker == null) {
            currentMarker = Marker(mapView).apply {
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                title = "Current Location"
            }
            mapView.overlays.add(currentMarker)
        }
        currentMarker?.position = pt
        mapView.invalidate()
    }

    private fun drawRouteLine() {
        if (routeLine == null) {
            routeLine = Polyline(mapView).apply {
                outlinePaint.color = Color.parseColor("#2563EB")
                outlinePaint.strokeWidth = 10f
            }
            mapView.overlays.add(routeLine)
        }
        routeLine?.setPoints(routePoints)
        mapView.invalidate()
    }

    private fun requestRuntimePermissions() {
        val perms = mutableListOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            perms.add(Manifest.permission.ACTIVITY_RECOGNITION)
        }
        ActivityCompat.requestPermissions(this, perms.toTypedArray(), 101)
    }

    @SuppressLint("MissingPermission")
    private fun fetchFreshLocation() {
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
            != PackageManager.PERMISSION_GRANTED
        ) {
            requestRuntimePermissions()
            return
        }
        tvLocationCity.text = "Updating GPS..."
        val cts = CancellationTokenSource()
        fusedLocationClient.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, cts.token)
            .addOnSuccessListener { loc ->
                if (loc != null) {
                    updateLocationUI(loc.latitude, loc.longitude)
                }
            }
    }

    private fun updateLocationUI(lat: Double, lng: Double) {
        val pt = GeoPoint(lat, lng)
        updateMapMarker(pt)
        val timeNow = SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date())
        tvLocationTime.text = "Updated $timeNow"

        Thread {
            var cityTitle = "Current Location"
            var fullAddress = "Lat: ${"%.5f".format(lat)}, Lng: ${"%.5f".format(lng)}"
            try {
                val geocoder = Geocoder(this, Locale.getDefault())
                @Suppress("DEPRECATION")
                val list = geocoder.getFromLocation(lat, lng, 1)
                if (!list.isNullOrEmpty()) {
                    val addr = list[0]
                    val subLoc = addr.subLocality ?: addr.thoroughfare ?: ""
                    val city = addr.locality ?: addr.subAdminArea ?: addr.adminArea ?: ""
                    cityTitle = listOf(subLoc, city).filter { it.isNotBlank() }.joinToString(", ")
                    if (cityTitle.isBlank()) cityTitle = city.ifBlank { "Current Location" }
                    fullAddress = addr.getAddressLine(0) ?: fullAddress
                }
            } catch (_: Exception) {}
            lastPlaceName = cityTitle
            runOnUiThread {
                tvLocationCity.text = cityTitle
                tvLocationFull.text = fullAddress
            }
        }.start()
    }

    private fun loadWeeklyChart() {
        llWeeklyChart.removeAllViews()
        val usm = getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val dp = resources.displayMetrics.density
        val dayFormat = SimpleDateFormat("EEE", Locale.getDefault())
        val dayTotals = mutableListOf<Pair<String, Long>>()

        for (i in 6 downTo 0) {
            val cal = Calendar.getInstance()
            cal.add(Calendar.DAY_OF_YEAR, -i)
            cal.set(Calendar.HOUR_OF_DAY, 0)
            cal.set(Calendar.MINUTE, 0)
            cal.set(Calendar.SECOND, 0)
            val start = cal.timeInMillis
            val end = if (i == 0) System.currentTimeMillis() else start + 86_400_000L
            val stats = usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, start, end)
            val totalMins = stats.sumOf { TimeUnit.MILLISECONDS.toMinutes(it.totalTimeInForeground) }.coerceAtMost(960)
            dayTotals.add(Pair(dayFormat.format(Date(start)), totalMins))
        }

        val maxMins = (dayTotals.maxOfOrNull { it.second } ?: 60L).coerceAtLeast(60L)
        for ((day, mins) in dayTotals) {
            val col = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
            }
            val barHeight = ((mins.toFloat() / maxMins) * 75 * dp).toInt().coerceAtLeast((6 * dp).toInt())
            val hrsText = if (mins >= 60) "${mins / 60}h" else "${mins}m"

            val tvVal = TextView(this).apply {
                text = hrsText
                textSize = 9f
                setTextColor(Color.parseColor("#6B7280"))
                gravity = Gravity.CENTER
            }
            val bar = View(this).apply {
                layoutParams = LinearLayout.LayoutParams((16 * dp).toInt(), barHeight).apply {
                    topMargin = (2 * dp).toInt()
                    bottomMargin = (4 * dp).toInt()
                }
                setBackgroundColor(Color.parseColor("#2563EB"))
            }
            val tvDay = TextView(this).apply {
                text = day
                textSize = 10f
                setTextColor(Color.parseColor("#4B5563"))
                gravity = Gravity.CENTER
            }
            col.addView(tvVal)
            col.addView(bar)
            col.addView(tvDay)
            llWeeklyChart.addView(col)
        }
    }

    private fun hasUsageStatsPermission(): Boolean {
        val appOps = getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val mode = appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), packageName)
        return mode == AppOpsManager.MODE_ALLOWED
    }

    private fun loadUsageStatsWithIcons() {
        btnUsageAccess.visibility = View.GONE
        llUsageList.removeAllViews()

        val usm = getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val cal = Calendar.getInstance()
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        val startTime = cal.timeInMillis
        val endTime = System.currentTimeMillis()

        val events = usm.queryEvents(startTime, endTime)
        val event = UsageEvents.Event()
        val lastStartMap = mutableMapOf<String, Long>()
        val usageMap = mutableMapOf<String, Long>()

        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            val pkg = event.packageName
            when (event.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> lastStartMap[pkg] = event.timeStamp
                UsageEvents.Event.ACTIVITY_PAUSED, UsageEvents.Event.ACTIVITY_STOPPED -> {
                    val start = lastStartMap.remove(pkg)
                    if (start != null && event.timeStamp > start) {
                        usageMap[pkg] = (usageMap[pkg] ?: 0L) + (event.timeStamp - start)
                    }
                }
            }
        }
        for ((pkg, start) in lastStartMap) {
            if (endTime > start) usageMap[pkg] = (usageMap[pkg] ?: 0L) + (endTime - start)
        }

        val pm = packageManager
        val topApps = usageMap.entries
            .filter { it.value >= 60_000 }
            .filter {
                !it.key.contains("launcher", true) &&
                !it.key.contains("systemui", true) &&
                it.key != "android"
            }
            .sortedByDescending { it.value }
            .take(15)

        tvTotalScreenTime.text = formatDuration(topApps.sumOf { it.value })
        val dp = resources.displayMetrics.density

        for ((idx, entry) in topApps.withIndex()) {
            val pkg = entry.key
            val appName = try {
                pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
            } catch (_: Exception) {
                pkg.substringAfterLast(".")
            }
            val appIcon = try { pm.getApplicationIcon(pkg) } catch (_: Exception) { null }

            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, (10 * dp).toInt(), 0, (10 * dp).toInt())
            }
            val iv = ImageView(this).apply {
                val sz = (38 * dp).toInt()
                layoutParams = LinearLayout.LayoutParams(sz, sz).apply { marginEnd = (12 * dp).toInt() }
                if (appIcon != null) setImageDrawable(appIcon)
            }
            val tvName = TextView(this).apply {
                text = appName
                textSize = 15f
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val tvTime = TextView(this).apply {
                text = formatDuration(entry.value)
                textSize = 14f
                typeface = Typeface.DEFAULT_BOLD
            }
            row.addView(iv)
            row.addView(tvName)
            row.addView(tvTime)
            llUsageList.addView(row)

            if (idx < topApps.lastIndex) {
                llUsageList.addView(View(this).apply {
                    layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, (1 * dp).toInt())
                    setBackgroundColor(Color.parseColor("#E5E7EB"))
                })
            }
        }
    }

    private fun formatDuration(ms: Long): String {
        val m = TimeUnit.MILLISECONDS.toMinutes(ms)
        return if (m >= 60) "${m / 60}h ${m % 60}m" else "${m}m"
    }

    override fun onResume() {
        super.onResume()
        mapView.onResume()
        stepSensor?.let { sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI) }
        if (hasUsageStatsPermission()) {
            loadUsageStatsWithIcons()
            loadWeeklyChart()
        } else {
            btnUsageAccess.visibility = View.VISIBLE
        }
        fetchFreshLocation()
    }

    override fun onPause() {
        super.onPause()
        mapView.onPause()
        sensorManager.unregisterListener(this)
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event?.sensor?.type == Sensor.TYPE_STEP_COUNTER) {
            val total = event.values[0].toInt()
            val prefs = getSharedPreferences("apna_prefs", Context.MODE_PRIVATE)
            val today = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())
            val savedDate = prprefs.getString("step_date", "")
            var baseline = prefs.getInt("step_baseline", -1)
            if (savedDate != today || baseline == -1 || total < baseline) {
                baseline = total
                prefs.edit().putString("step_date", today).putInt("step_baseline", baseline).apply()
            }
            val todaySteps = (total - baseline).coerceAtLeast(0)
            tvSteps.text = NumberFormat.getNumberInstance(Locale("en", "IN")).format(todaySteps)
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
}

