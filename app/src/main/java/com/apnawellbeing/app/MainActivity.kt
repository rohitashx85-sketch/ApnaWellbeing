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
import androidx.core.app.ActivityCompat
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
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
    private lateinit var tvSteps: TextView
    private lateinit var tvStepSubtitle: TextView
    private lateinit var tvLocationCity: TextView
    private lateinit var tvLocationFull: TextView
    private lateinit var tvLocationTime: TextView
    private lateinit var tvTotalScreenTime: TextView
    private lateinit var btnUsageAccess: Button
    private lateinit var llUsageList: LinearLayout
    private lateinit var tvParentalStatus: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        tvDateSubtitle = findViewById(R.id.tvDateSubtitle)
        tvSteps = findViewById(R.id.tvSteps)
        tvStepSubtitle = findViewById(R.id.tvStepSubtitle)
        tvLocationCity = findViewById(R.id.tvLocationCity)
        tvLocationFull = findViewById(R.id.tvLocationFull)
        tvLocationTime = findViewById(R.id.tvLocationTime)
        tvTotalScreenTime = findViewById(R.id.tvTotalScreenTime)
        btnUsageAccess = findViewById(R.id.btnUsageAccess)
        llUsageList = findViewById(R.id.llUsageList)
        tvParentalStatus = findViewById(R.id.tvParentalStatus)

        val dateFormat = SimpleDateFormat("EEEE, d MMM yyyy", Locale.getDefault())
        tvDateSubtitle.text = dateFormat.format(Date())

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
            if (hasUsageStatsPermission()) loadUsageStatsWithIcons()
            Toast.makeText(this, "Refreshing data...", Toast.LENGTH_SHORT).show()
        }

        findViewById<Button>(R.id.btnRefreshLocation).setOnClickListener {
            fetchFreshLocation()
        }

        btnUsageAccess.setOnClickListener {
            if (!hasUsageStatsPermission()) {
                startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
                Toast.makeText(this, "ApnaWellbeing ko Usage Access allow karein", Toast.LENGTH_LONG).show()
            } else {
                loadUsageStatsWithIcons()
            }
        }

        findViewById<Button>(R.id.btnUnlock).setOnClickListener {
            val pin = findViewById<EditText>(R.id.etPin).text.toString()
            if (pin == "1234") {
                tvParentalStatus.text = "Unlocked"
                tvParentalStatus.setTextColor(Color.parseColor("#16A34A"))
            } else {
                tvParentalStatus.text = "Wrong PIN"
                tvParentalStatus.setTextColor(Color.parseColor("#DC2626"))
            }
        }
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
            .addOnSuccessListener { location ->
                if (location != null) {
                    updateLocationUI(location.latitude, location.longitude)
                } else {
                    fusedLocationClient.lastLocation.addOnSuccessListener { lastLoc ->
                        if (lastLoc != null) {
                            updateLocationUI(lastLoc.latitude, lastLoc.longitude)
                        } else {
                            tvLocationCity.text = "GPS Off"
                            tvLocationFull.text = "Location (GPS) on karein aur Refresh Location dabayein."
                        }
                    }
                }
            }
            .addOnFailureListener {
                tvLocationCity.text = "Location Error"
                tvLocationFull.text = "Internet aur GPS on karke dobara try karein."
            }
    }

    private fun updateLocationUI(lat: Double, lng: Double) {
        val timeNow = SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date())
        tvLocationTime.text = "Updated $timeNow"

        Thread {
            var cityTitle = "Location Found"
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

            runOnUiThread {
                tvLocationCity.text = cityTitle
                tvLocationFull.text = fullAddress
            }
        }.start()
    }

    private fun hasUsageStatsPermission(): Boolean {
        val appOps = getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val mode = appOps.checkOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS,
            Process.myUid(),
            packageName
        )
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
                UsageEvents.Event.ACTIVITY_RESUMED -> {
                    lastStartMap[pkg] = event.timeStamp
                }
                UsageEvents.Event.ACTIVITY_PAUSED,
                UsageEvents.Event.ACTIVITY_STOPPED -> {
                    val start = lastStartMap.remove(pkg)
                    if (start != null && event.timeStamp > start) {
                        usageMap[pkg] = (usageMap[pkg] ?: 0L) + (event.timeStamp - start)
                    }
                }
            }
        }

        for ((pkg, start) in lastStartMap) {
            if (endTime > start) {
                usageMap[pkg] = (usageMap[pkg] ?: 0L) + (endTime - start)
            }
        }

        val pm = packageManager
        val topApps = usageMap.entries
            .filter { it.value >= 60_000 }
            .filter {
                !it.key.contains("launcher", ignoreCase = true) &&
                !it.key.contains("systemui", ignoreCase = true) &&
                it.key != "android"
            }
            .sortedByDescending { it.value }
            .take(15)

        val totalMs = topApps.sumOf { it.value }
        tvTotalScreenTime.text = formatDuration(totalMs)

        if (topApps.isEmpty()) {
            val emptyTv = TextView(this).apply {
                text = "Aaj ka koi app usage data nahi mila."
                setTextColor(Color.parseColor("#6B7280"))
                textSize = 14f
                setPadding(0, 12, 0, 12)
            }
            llUsageList.addView(emptyTv)
            return
        }

        val dp = resources.displayMetrics.density
        for ((index, entry) in topApps.withIndex()) {
            val pkg = entry.key
            val timeMs = entry.value

            val appName = try {
                pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
            } catch (_: Exception) {
                pkg.substringAfterLast(".")
            }
            val appIcon = try {
                pm.getApplicationIcon(pkg)
            } catch (_: Exception) {
                null
            }

            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, (10 * dp).toInt(), 0, (10 * dp).toInt())
            }

            val iv = ImageView(this).apply {
                val size = (40 * dp).toInt()
                layoutParams = LinearLayout.LayoutParams(size, size).apply {
                    marginEnd = (14 * dp).toInt()
                }
                if (appIcon != null) setImageDrawable(appIcon)
            }

            val tvName = TextView(this).apply {
                text = appName
                textSize = 15f
                setTextColor(Color.parseColor("#111827"))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }

            val tvTime = TextView(this).apply {
                text = formatDuration(timeMs)
                textSize = 14f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.parseColor("#374151"))
            }

            row.addView(iv)
            row.addView(tvName)
            row.addView(tvTime)
            llUsageList.addView(row)

            if (index < topApps.lastIndex) {
                val divider = View(this).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        (1 * dp).toInt()
                    )
                    setBackgroundColor(Color.parseColor("#F3F4F6"))
                }
                llUsageList.addView(divider)
            }
        }
    }

    private fun formatDuration(ms: Long): String {
        val totalMins = TimeUnit.MILLISECONDS.toMinutes(ms)
        val hrs = totalMins / 60
        val mins = totalMins % 60
        return if (hrs > 0) "${hrs}h ${mins}m" else "${mins}m"
    }

    override fun onResume() {
        super.onResume()
        stepSensor?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI)
        }
        if (hasUsageStatsPermission()) {
            loadUsageStatsWithIcons()
        } else {
            btnUsageAccess.visibility = View.VISIBLE
        }
        fetchFreshLocation()
    }

    override fun onPause() {
        super.onPause()
        sensorManager.unregisterListener(this)
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event?.sensor?.type == Sensor.TYPE_STEP_COUNTER) {
            val totalSinceReboot = event.values[0].toInt()
            val prefs = getSharedPreferences("apna_prefs", Context.MODE_PRIVATE)
            val today = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())
            val savedDate = prefs.getString("step_date", "")
            var baseline = prefs.getInt("step_baseline", -1)

            if (savedDate != today || baseline == -1 || totalSinceReboot < baseline) {
                baseline = totalSinceReboot
                prefs.edit()
                    .putString("step_date", today)
                    .putInt("step_baseline", baseline)
                    .apply()
            }
            val todaySteps = (totalSinceReboot - baseline).coerceAtLeast(0)
            val formatted = NumberFormat.getNumberInstance(Locale("en", "IN")).format(todaySteps)
            tvSteps.text = formatted
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
}
