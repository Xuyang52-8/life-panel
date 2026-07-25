package com.systempanel.app.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import kotlin.coroutines.resume

/**
 * 念叨模式可选定位（SPEC_v0.2 §4）：
 * 已授权 ACCESS_COARSE_LOCATION 时，优先 GMS FusedLocation 取当前位置，
 * 失败降级 LocationManager 最后已知位置；再用 Geocoder 反查大概地名（如"江宁区"）。
 * 全程失败静默返回 null。
 */
object LocationHelper {

    /** 定位结果：大概地名 + 经纬度 */
    data class CoarsePlace(
        val name: String?,
        val lat: Double,
        val lng: Double
    )

    /** 是否已授权粗略定位 */
    fun hasLocationPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

    /** 取一次粗略定位（未授权/失败静默返回 null） */
    @SuppressLint("MissingPermission") // 调用前已检查权限
    suspend fun fetchCoarsePlace(context: Context): CoarsePlace? {
        if (!hasLocationPermission(context)) return null
        val location = fetchGmsLocation(context) ?: fetchLastKnownLocation(context) ?: return null
        val name = reverseGeocode(context, location.latitude, location.longitude)
        return CoarsePlace(name = name, lat = location.latitude, lng = location.longitude)
    }

    /** GMS FusedLocation 取当前位置（5 秒超时，Play 服务不可用时返回 null） */
    @SuppressLint("MissingPermission")
    private suspend fun fetchGmsLocation(context: Context): Location? {
        return try {
            withTimeoutOrNull(5000L) {
                suspendCancellableCoroutine<Location?> { cont ->
                    try {
                        LocationServices.getFusedLocationProviderClient(context)
                            .getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, null)
                            .addOnSuccessListener { cont.resume(it) }
                            .addOnFailureListener { cont.resume(null) }
                    } catch (e: Exception) {
                        cont.resume(null) // GMS 不存在等场景静默失败
                    }
                }
            }
        } catch (e: Exception) {
            null
        }
    }

    /** 降级：系统 LocationManager 最后已知位置（网络/被动提供者） */
    @SuppressLint("MissingPermission")
    private fun fetchLastKnownLocation(context: Context): Location? {
        return try {
            val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
            lm.getProviders(true)
                .mapNotNull { provider ->
                    try {
                        lm.getLastKnownLocation(provider)
                    } catch (e: Exception) {
                        null
                    }
                }
                .maxByOrNull { it.time }
        } catch (e: Exception) {
            null
        }
    }

    /** Geocoder 反查大概地名：优先区县（subLocality），失败静默返回 null */
    @Suppress("DEPRECATION") // minSdk 26 下同步接口仍可用（异步版为 API 33+）
    private suspend fun reverseGeocode(context: Context, lat: Double, lng: Double): String? =
        withContext(Dispatchers.IO) {
            try {
                val addresses = Geocoder(context, Locale.getDefault()).getFromLocation(lat, lng, 1)
                val addr = addresses?.firstOrNull()
                addr?.subLocality ?: addr?.locality ?: addr?.adminArea
            } catch (e: Exception) {
                null
            }
        }
}
