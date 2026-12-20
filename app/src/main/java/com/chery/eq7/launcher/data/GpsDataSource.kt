package com.chery.eq7.launcher.data

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import androidx.core.content.ContextCompat

/**
 * Real hardware GPS provider for compass heading, fallback speed, lock state,
 * and coordinates (used exclusively for sunrise/sunset auto-theme calculation).
 */
class GpsDataSource(
    private val context: Context,
    private val onLocation: (
        speedKmh: Float?,
        bearingDeg: Float?,
        latitude: Double?,
        longitude: Double?,
        locked: Boolean
    ) -> Unit
) : LocationListener {
    private val locationManager =
        context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    private var active = false

    @SuppressLint("MissingPermission")
    fun start() {
        if (active) return
        val fine = ContextCompat.checkSelfPermission(
            context, android.Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        if (!fine) {
            onLocation(null, null, null, null, false)
            return
        }
        active = true
        try {
            if (locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                locationManager.requestLocationUpdates(
                    LocationManager.GPS_PROVIDER, 250L, 0f, this
                )
            } else {
                active = false
                onLocation(null, null, null, null, false)
            }
        } catch (_: Throwable) {
            active = false
            onLocation(null, null, null, null, false)
        }
    }

    fun stop() {
        if (!active) return
        active = false
        try {
            locationManager.removeUpdates(this)
        } catch (_: Throwable) {
        }
    }

    override fun onLocationChanged(location: Location) {
        val spd = if (location.hasSpeed()) location.speed * 3.6f else null
        val brg = if (location.hasBearing()) location.bearing else null
        onLocation(spd, brg, location.latitude, location.longitude, true)
    }

    @Deprecated("Deprecated in Java")
    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
    override fun onProviderEnabled(provider: String) {}
    override fun onProviderDisabled(provider: String) {
        onLocation(null, null, null, null, false)
    }
}
