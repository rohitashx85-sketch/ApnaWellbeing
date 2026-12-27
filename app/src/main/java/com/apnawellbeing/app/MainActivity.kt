package com.apnawellbeing.app

import android.Manifest
import android.annotation.SuppressLint
import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.provider.Settings
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationServices
import java.util.Calendar
import java.util.concurrent.TimeUnit

class MainActivity : AppCompatActivity(), SensorEventListener {

    private lateinit var sensorManager: SensorManager
    private var stepSensor: Sensor? = null
    private lateinit var fusedLocationClient: FusedLocationProviderClient

    private lateinit var tvSteps: TextView
    private lateinit var tvLocation: TextView
    private lateinit var tvUsage: TextView
    private lateinit var tvParentalStatus: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        tvSteps = findViewById(R.id.tvSteps)
        tvLocation = findViewById(R.id.tvLocation)
        tvUsage = findViewById(R.id.tvUsage)
        tvParentalStatus = findViewById(R.id.tvParentalStatus)

        // Setup Step Sensor
        sensorManager = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        stepSensor = sensorManager.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)
        if (stepSensor == null) {
            tvSteps.text = "Step sensor is phone mein nahi hai"
        }

        // Setup Location
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)

        requestRuntimePermissions()

        findViewById<Button>(R.id.btnRefreshLocation).setOnClickListener {
            fetchCurrentLocation()
        }

        findViewById<Button>(R.id.btnUsageAccess).setOnClickListener {
            if (!hasUsageStatsPermission()) {
                startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
                Toast.makeText(this, "ApnaWellbeing ko Usage Access allow karein", Toast.LENGTH_LONG).show()
            } else {
                loadUsageStats()
            }
        }

        findViewById<Button>(R.id.btnUnlock).setOnClickListener {
            val pin = findViewById<EditText>(R.id.etPin).text.toString()
            if (pin == "1234") {
                tvParentalStatus.text = "Status: Unlocked! (Firebase sync add karne ke liye ready)"
                tvParentalStatus.setTextColor(0xFF16A34A.toInt())
            } else {
                tvParentalStatus.text = "Status: Galat PIN!"
                tvParentalStatus.setTextColor(0xFFDC2626.toInt())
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
    private fun fetchCurrentLocation() {
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
            != PackageManager.PERMISSION_GRANTED
        ) {
            requestRuntimePermissions()
            return
        }
        fusedLocationClient.lastLocation.addOnSuccessListener { location ->
            if (location != null) {
                tvLocation.text = "Lat: ${location.latitude}\nLng: ${location.longitude}"
            } else {
                tvLocation.text = "GPS on karein aur dobara try karein."
            }
        }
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

    private fun loadUsageStats() {
        val usm = getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val cal = Calendar.getInstance()
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)

        val stats = usm.queryUsageStats(
            UsageStatsManager.INTERVAL_DAILY,
            cal.timeInMillis,
            System.currentTimeMillis()
        )

        val topApps = stats
            .filter { it.totalTimeInForeground > 60_000 }
            .sortedByDescending { it.totalTimeInForeground }
            .take(10)

        if (topApps.isEmpty()) {
            tvUsage.text = "Aaj ka koi usage data nahi mila."
            return
        }

        val sb = StringBuilder()
        for (app in topApps) {
            val mins = TimeUnit.MILLISECONDS.toMinutes(app.totalTimeInForeground)
            val appName = app.packageName.substringAfterLast(".")
            sb.append("• $appName: $mins min\n")
        }
        tvUsage.text = sb.toString()
    }

    override fun onResume() {
        super.onResume()
        stepSensor?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI)
        }
        if (hasUsageStatsPermission()) {
            loadUsageStats()
        }
    }

    override fun onPause() {
        super.onPause()
        sensorManager.unregisterListener(this)
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event?.sensor?.type == Sensor.TYPE_STEP_COUNTER) {
            val steps = event.values[0].toInt()
            tvSteps.text = "Steps: $steps"
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
}
