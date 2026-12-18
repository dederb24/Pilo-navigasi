package id.pilo.app

import java.util.Locale
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

object Geo {
    fun distanceMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6371000.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2).pow(2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).pow(2)
        return 2 * r * asin(min(1.0, sqrt(a)))
    }

    fun fmtDistance(m: Double): String =
        if (m >= 1000) String.format(Locale("id", "ID"), "%.1f km", m / 1000)
        else "${(m / 10).roundToInt() * 10} m"

    /** Contoh: "45 menit", "1 j 20 m". */
    fun fmtRemaining(sec: Long): String {
        val m = (sec + 59) / 60
        return if (m >= 60) "${m / 60} j ${m % 60} m" else "$m menit"
    }
}
