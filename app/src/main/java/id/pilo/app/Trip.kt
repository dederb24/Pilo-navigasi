package id.pilo.app

import android.content.Context

/** Data satu perjalanan. Disimpan di SharedPreferences supaya layanan bisa lanjut bila proses dimatikan sistem. */
data class Trip(
    val name: String,
    val lat: Double,
    val lon: Double,
    val earlyKm: Double,
    val earlyMin: Int,
    val finalKm: Double,
    val finalMin: Int,
    val eco: Boolean,
    val startedAt: Long,
    var earlyFired: Boolean = false,
    var finalFired: Boolean = false,
    val originLat: Double = Double.NaN,
    val originLon: Double = Double.NaN,
    val originName: String = ""
) {
    fun save(ctx: Context) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean("active", true)
            .putString("name", name)
            .putString("lat", lat.toString())
            .putString("lon", lon.toString())
            .putString("earlyKm", earlyKm.toString())
            .putInt("earlyMin", earlyMin)
            .putString("finalKm", finalKm.toString())
            .putInt("finalMin", finalMin)
            .putBoolean("eco", eco)
            .putLong("startedAt", startedAt)
            .putBoolean("earlyFired", earlyFired)
            .putBoolean("finalFired", finalFired)
            .putString("oLat", originLat.toString())
            .putString("oLon", originLon.toString())
            .putString("oName", originName)
            .apply()
    }

    fun saveFlags(ctx: Context) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean("earlyFired", earlyFired)
            .putBoolean("finalFired", finalFired)
            .apply()
    }

    companion object {
        private const val PREFS = "pilo_trip"

        fun load(ctx: Context): Trip? {
            val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            if (!p.getBoolean("active", false)) return null
            return try {
                Trip(
                    name = p.getString("name", "Tujuan") ?: "Tujuan",
                    lat = (p.getString("lat", "0") ?: "0").toDouble(),
                    lon = (p.getString("lon", "0") ?: "0").toDouble(),
                    earlyKm = (p.getString("earlyKm", "3") ?: "3").toDouble(),
                    earlyMin = p.getInt("earlyMin", 10),
                    finalKm = (p.getString("finalKm", "1") ?: "1").toDouble(),
                    finalMin = p.getInt("finalMin", 3),
                    eco = p.getBoolean("eco", true),
                    startedAt = p.getLong("startedAt", System.currentTimeMillis()),
                    earlyFired = p.getBoolean("earlyFired", false),
                    finalFired = p.getBoolean("finalFired", false),
                    originLat = (p.getString("oLat", "NaN") ?: "NaN").toDouble(),
                    originLon = (p.getString("oLon", "NaN") ?: "NaN").toDouble(),
                    originName = p.getString("oName", "") ?: ""
                )
            } catch (e: Exception) {
                null
            }
        }

        fun clear(ctx: Context) {
            ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
        }
    }
}

/** Keadaan perjalanan yang dibaca layar (diisi oleh TripService, satu proses yang sama). */
object TripState {
    enum class Phase { IDLE, MEASURE, SLEEP, ACTIVE }

    @Volatile var phase = Phase.IDLE
    @Volatile var distanceM = -1.0
    @Volatile var etaAtMs = 0L
    @Volatile var note = ""
    @Volatile var destName = ""

    fun reset() {
        phase = Phase.IDLE
        distanceM = -1.0
        etaAtMs = 0L
        note = ""
        destName = ""
    }
}
