package id.pilo.app

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Otak aplikasi. Alur hemat baterai:
 *  MEASURE (GPS aktif ~10 menit, ukur kecepatan) -> SLEEP (GPS mati, bangun terjadwal + cek singkat berkala)
 *  -> ACTIVE (GPS aktif lagi 30-60 menit sebelum tiba, alarm tahap 1 dan tahap 2).
 */
class TripService : Service(), LocationListener {

    companion object {
        const val ACTION_START = "id.pilo.app.START"
        const val ACTION_STOP = "id.pilo.app.STOP"
        const val ACTION_WAKE = "id.pilo.app.WAKE"
        const val ACTION_BACKUP = "id.pilo.app.BACKUP"
        const val ACTION_DISMISS = "id.pilo.app.DISMISS"

        private const val CH_TRIP = "pilo_trip"
        private const val CH_ALARM = "pilo_alarm"
        private const val NOTIF_TRIP = 1
        private const val NOTIF_ALARM = 2
        private const val CODE_WAKE = 10
        private const val CODE_BACKUP = 11

        private const val MEASURE_MS = 10 * 60 * 1000L
        private const val LIGHT_CHECK_EVERY_MS = 10 * 60 * 1000L
        private const val LIGHT_CHECK_TIMEOUT_MS = 45 * 1000L
        private const val WINDOW_MS = 8 * 60 * 1000L

        fun start(ctx: Context, trip: Trip) {
            trip.save(ctx)
            ContextCompat.startForegroundService(
                ctx,
                Intent(ctx, TripService::class.java).setAction(ACTION_START)
            )
        }
    }

    private lateinit var lm: LocationManager
    private val handler = Handler(Looper.getMainLooper())

    private var trip: Trip? = null
    private var phase = TripState.Phase.IDLE

    private val samples = ArrayDeque<Pair<Long, Double>>() // (waktu, jarak ke tujuan)
    private var measureStart = 0L
    private var cruiseSpeed = 0.0 // m/s, kecepatan mendekati tujuan
    private var sleepWakeAt = 0L
    private var leadSec = 0L
    private var updatesActive = false
    private var currentInterval = 0L
    private var lightCheck = false
    private var lastFixAt = 0L
    private var lastDist = -1.0
    private var lastEtaSec = -1L
    private var currentStage = 0
    private var lastNotifAt = 0L
    private var scheduledBackupAt = 0L
    private var lightWakeLock: PowerManager.WakeLock? = null

    private val lightTimeout = Runnable {
        if (phase == TripState.Phase.SLEEP && lightCheck) endLightCheck()
    }

    override fun onCreate() {
        super.onCreate()
        lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        createChannels()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        showForeground()
        val action = intent?.action
        when (action) {
            ACTION_START -> {
                val t = Trip.load(this) ?: run {
                    stopSelf()
                    return START_NOT_STICKY
                }
                beginTrip(t, resume = false)
            }
            ACTION_STOP -> endTrip()
            else -> {
                if (trip == null) {
                    val t = Trip.load(this) ?: run {
                        stopSelf()
                        return START_NOT_STICKY
                    }
                    beginTrip(t, resume = true)
                }
                when (action) {
                    ACTION_WAKE -> onWake()
                    ACTION_BACKUP -> onBackup()
                    ACTION_DISMISS -> onDismiss(intent?.getIntExtra("stage", 2) ?: 2)
                    else -> {}
                }
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        stopUpdates()
        AlarmPlayer.stop()
        releaseLightWl()
        super.onDestroy()
    }

    // ------------------------------------------------------------------ perjalanan

    @SuppressLint("MissingPermission")
    private fun beginTrip(t: Trip, resume: Boolean) {
        cancelAlarm(ACTION_WAKE, CODE_WAKE)
        cancelAlarm(ACTION_BACKUP, CODE_BACKUP)
        AlarmPlayer.stop()
        handler.removeCallbacksAndMessages(null)
        stopUpdates()

        trip = t
        samples.clear()
        measureStart = System.currentTimeMillis()
        lastFixAt = 0L
        lastDist = -1.0
        lastEtaSec = -1L
        cruiseSpeed = 0.0
        lightCheck = false
        scheduledBackupAt = 0L
        currentStage = 0

        TripState.destName = t.name
        TripState.etaAtMs = 0L
        TripState.distanceM = -1.0

        if (t.eco && !resume) {
            phase = TripState.Phase.MEASURE
            TripState.note = "Mengukur kecepatan perjalanan (GPS aktif sebentar)"
        } else {
            phase = TripState.Phase.ACTIVE
            TripState.note = "GPS aktif terus"
        }
        TripState.phase = phase

        try {
            val seed = lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                ?: lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
            if (seed != null) {
                lastDist = Geo.distanceMeters(seed.latitude, seed.longitude, t.lat, t.lon)
                TripState.distanceM = lastDist
            }
        } catch (e: Exception) {
        }

        if (lastDist < 0 && !t.originLat.isNaN()) {
            // Belum ada lokasi GPS: pakai titik awal pilihan pengguna untuk jarak sementara.
            lastDist = Geo.distanceMeters(t.originLat, t.originLon, t.lat, t.lon)
            TripState.distanceM = lastDist
        }

        requestUpdates(intervalFor(lastDist))
        updateNotification(true)
    }

    private fun endTrip() {
        AlarmPlayer.stop()
        cancelAlarm(ACTION_WAKE, CODE_WAKE)
        cancelAlarm(ACTION_BACKUP, CODE_BACKUP)
        stopUpdates()
        handler.removeCallbacksAndMessages(null)
        releaseLightWl()
        getSystemService(NotificationManager::class.java).cancel(NOTIF_ALARM)
        Trip.clear(this)
        trip = null
        phase = TripState.Phase.IDLE
        TripState.reset()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    // ------------------------------------------------------------------ lokasi

    override fun onLocationChanged(loc: Location) {
        val t = trip ?: return
        if (loc.hasAccuracy() && loc.accuracy > 1500f) return
        val now = System.currentTimeMillis()
        lastFixAt = now
        val d = Geo.distanceMeters(loc.latitude, loc.longitude, t.lat, t.lon)
        lastDist = d

        if (phase == TripState.Phase.SLEEP) {
            if (lightCheck) handleLightFix(t, d, now)
            return
        }

        val firstFix = samples.isEmpty()
        samples.addLast(now to d)
        while (samples.size > 2 && now - samples.first().first > WINDOW_MS) samples.removeFirst()

        if (firstFix && d <= t.earlyKm * 1000) {
            // Mulai perjalanan sudah dekat tujuan: lewati tahap 1 supaya tidak langsung berbunyi.
            t.earlyFired = true
            t.saveFlags(this)
        }

        val v = closingSpeed()
        if (v > 0) cruiseSpeed = v
        lastEtaSec = when {
            v > 0 -> (d / v).toLong()
            cruiseSpeed > 0 -> (d / cruiseSpeed).toLong()
            else -> -1L
        }

        if (phase == TripState.Phase.MEASURE) {
            if (firstFix && d < 10_000) {
                enterActive("Tujuan dekat, GPS tetap aktif")
            } else if (now - measureStart >= MEASURE_MS) {
                finishMeasure(t)
            }
        }

        if (phase == TripState.Phase.ACTIVE) {
            requestUpdates(intervalFor(d))
            if (lastEtaSec >= 0) {
                scheduleBackup(now + lastEtaSec * 1000 - t.finalMin * 60_000L)
            }
        }

        checkStages(t, d)
        publishState()
        updateNotification(false)
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}

    override fun onProviderEnabled(provider: String) {}

    override fun onProviderDisabled(provider: String) {}

    @SuppressLint("MissingPermission")
    private fun requestUpdates(intervalMs: Long) {
        if (updatesActive && currentInterval == intervalMs) return
        stopUpdates()
        try {
            lm.requestLocationUpdates(
                LocationManager.GPS_PROVIDER, intervalMs, 0f, this, Looper.getMainLooper()
            )
            if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                lm.requestLocationUpdates(
                    LocationManager.NETWORK_PROVIDER, intervalMs, 0f, this, Looper.getMainLooper()
                )
            }
            updatesActive = true
            currentInterval = intervalMs
        } catch (e: Exception) {
            TripState.note = "Izin lokasi belum diberikan atau GPS mati"
        }
    }

    private fun stopUpdates() {
        try {
            lm.removeUpdates(this)
        } catch (e: Exception) {
        }
        updatesActive = false
        currentInterval = 0L
    }

    /** Interval GPS adaptif: jarang saat masih jauh, rapat saat dekat. */
    private fun intervalFor(distM: Double): Long = when {
        distM < 0 -> 5_000L
        distM > 20_000 -> 20_000L
        distM > 8_000 -> 10_000L
        distM > 3_000 -> 5_000L
        else -> 2_000L
    }

    /** Kecepatan mendekati tujuan (m/s) dari jarak lurus yang berkurang; -1 bila belum bisa dihitung. */
    private fun closingSpeed(): Double {
        if (samples.size < 2) return -1.0
        val first = samples.first()
        val last = samples.last()
        val dt = (last.first - first.first) / 1000.0
        if (dt < 90) return -1.0
        val v = (first.second - last.second) / dt
        return if (v > 1.0) v else -1.0
    }

    // ------------------------------------------------------------------ fase hemat baterai

    private fun finishMeasure(t: Trip) {
        val eta = lastEtaSec
        if (eta < 0) {
            enterActive("Belum bisa memperkirakan waktu, GPS tetap aktif")
            return
        }
        val lead = if (eta >= 120 * 60) 60 * 60L else 30 * 60L
        if (eta - lead < 15 * 60) {
            enterActive("Perjalanan singkat, GPS tetap aktif")
        } else {
            enterSleep(t, eta, lead)
        }
    }

    private fun enterSleep(t: Trip, etaSec: Long, lead: Long) {
        stopUpdates()
        phase = TripState.Phase.SLEEP
        TripState.phase = phase
        leadSec = lead
        val now = System.currentTimeMillis()
        val etaAt = now + etaSec * 1000
        sleepWakeAt = etaAt - lead * 1000
        TripState.etaAtMs = etaAt
        scheduleBackup(etaAt - t.finalMin * 60_000L)
        scheduleNextWake()
        setSleepNote()
        updateNotification(true)
    }

    private fun setSleepNote() {
        TripState.note = "Hemat baterai: GPS aktif lagi sekitar pukul " + fmtClock(sleepWakeAt)
    }

    private fun scheduleNextWake() {
        val now = System.currentTimeMillis()
        val next = min(sleepWakeAt, now + LIGHT_CHECK_EVERY_MS)
        scheduleAt(ACTION_WAKE, CODE_WAKE, max(next, now + 5_000))
    }

    private fun onWake() {
        if (phase != TripState.Phase.SLEEP) return
        val now = System.currentTimeMillis()
        if (now >= sleepWakeAt - 20_000) {
            enterActive("GPS aktif kembali, mendekati tujuan")
        } else {
            startLightCheck()
        }
    }

    @Suppress("DEPRECATION")
    private fun startLightCheck() {
        lightCheck = true
        try {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            lightWakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "pilo:light").apply {
                acquire(70_000L)
            }
        } catch (e: Exception) {
        }
        requestUpdates(1000L)
        handler.postDelayed(lightTimeout, LIGHT_CHECK_TIMEOUT_MS)
        TripState.note = "Cek lokasi singkat"
    }

    private fun handleLightFix(t: Trip, d: Double, now: Long) {
        handler.removeCallbacks(lightTimeout)
        val speed = if (cruiseSpeed > 1.0) cruiseSpeed else 10.0
        val etaNow = (d / speed).toLong()
        if (d <= t.earlyKm * 1000 * 1.5 || etaNow - leadSec < 5 * 60) {
            lightCheck = false
            releaseLightWl()
            enterActive("GPS aktif kembali, mendekati tujuan")
            checkStages(t, d)
            publishState()
            return
        }
        val etaAt = now + etaNow * 1000
        sleepWakeAt = etaAt - leadSec * 1000
        TripState.etaAtMs = etaAt
        TripState.distanceM = d
        scheduleBackup(etaAt - t.finalMin * 60_000L)
        endLightCheck()
    }

    private fun endLightCheck() {
        handler.removeCallbacks(lightTimeout)
        stopUpdates()
        lightCheck = false
        releaseLightWl()
        scheduleNextWake()
        setSleepNote()
        updateNotification(true)
    }

    private fun releaseLightWl() {
        try {
            if (lightWakeLock?.isHeld == true) lightWakeLock?.release()
        } catch (e: Exception) {
        }
        lightWakeLock = null
    }

    private fun enterActive(note: String) {
        val fromSleep = phase == TripState.Phase.SLEEP
        cancelAlarm(ACTION_WAKE, CODE_WAKE)
        handler.removeCallbacks(lightTimeout)
        lightCheck = false
        releaseLightWl()
        if (fromSleep) samples.clear()
        phase = TripState.Phase.ACTIVE
        TripState.phase = phase
        TripState.note = note
        requestUpdates(intervalFor(lastDist))
        updateNotification(true)
    }

    // ------------------------------------------------------------------ alarm

    private fun checkStages(t: Trip, d: Double) {
        if (phase == TripState.Phase.SLEEP || phase == TripState.Phase.IDLE) return
        val etaMin = if (lastEtaSec >= 0) lastEtaSec / 60.0 else Double.MAX_VALUE
        val finalHit = d <= t.finalKm * 1000 || etaMin <= t.finalMin
        val earlyHit = (t.earlyKm > 0 && d <= t.earlyKm * 1000) || (t.earlyMin > 0 && etaMin <= t.earlyMin)
        if (!t.finalFired && finalHit) {
            fire(2)
        } else if (!t.earlyFired && !t.finalFired && earlyHit) {
            fire(1)
        }
    }

    private fun onBackup() {
        val t = trip ?: return
        scheduledBackupAt = 0L
        if (t.finalFired) return
        val blind = System.currentTimeMillis() - lastFixAt > 4 * 60_000L
        if (blind || phase == TripState.Phase.SLEEP) fire(2)
    }

    private fun fire(stage: Int) {
        val t = trip ?: return
        if (stage == 2) {
            t.finalFired = true
            t.earlyFired = true
        } else {
            t.earlyFired = true
        }
        t.saveFlags(this)
        currentStage = max(currentStage, stage)
        if (phase != TripState.Phase.ACTIVE) enterActive("GPS aktif, alarm berbunyi")
        AlarmPlayer.start(this)
        showAlarmNotification(stage)
        try {
            startActivity(alarmIntent(stage))
        } catch (e: Exception) {
        }
    }

    private fun onDismiss(stage: Int) {
        if (stage < currentStage) {
            // Ada tahap yang lebih tinggi sedang berbunyi: jangan dimatikan oleh tombol tahap lama.
            showAlarmNotification(currentStage)
            return
        }
        AlarmPlayer.stop()
        getSystemService(NotificationManager::class.java).cancel(NOTIF_ALARM)
        if (stage >= 2) {
            endTrip()
        } else {
            currentStage = 0
        }
    }

    private fun alarmIntent(stage: Int): Intent =
        Intent(this, AlarmActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra("stage", stage)

    private fun showAlarmNotification(stage: Int) {
        val name = trip?.name ?: "tujuan"
        val full = PendingIntent.getActivity(
            this, 20 + stage, alarmIntent(stage),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val dismiss = PendingIntent.getService(
            this, 30 + stage,
            Intent(this, TripService::class.java).setAction(ACTION_DISMISS).putExtra("stage", stage),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val n = NotificationCompat.Builder(this, CH_ALARM)
            .setSmallIcon(R.drawable.ic_stat_pilo)
            .setContentTitle(if (stage == 2) "Siap-siap turun!" else "Sebentar lagi sampai")
            .setContentText(name)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setFullScreenIntent(full, true)
            .setContentIntent(full)
            .addAction(0, if (stage == 2) "Sudah turun" else "Saya sudah bangun", dismiss)
            .build()
        try {
            getSystemService(NotificationManager::class.java).notify(NOTIF_ALARM, n)
        } catch (e: Exception) {
        }
    }

    // ------------------------------------------------------------------ jadwal (AlarmManager)

    private fun alarmPi(action: String, code: Int): PendingIntent =
        PendingIntent.getForegroundService(
            this, code,
            Intent(this, TripService::class.java).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    /** setAlarmClock: tepat waktu, menembus mode Doze, dan tidak butuh izin khusus. */
    private fun scheduleAt(action: String, code: Int, timeMs: Long) {
        try {
            val am = getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val show = PendingIntent.getActivity(
                this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
            )
            am.setAlarmClock(AlarmManager.AlarmClockInfo(timeMs, show), alarmPi(action, code))
        } catch (e: Exception) {
        }
    }

    private fun cancelAlarm(action: String, code: Int) {
        try {
            val am = getSystemService(Context.ALARM_SERVICE) as AlarmManager
            am.cancel(alarmPi(action, code))
        } catch (e: Exception) {
        }
    }

    private fun scheduleBackup(timeMs: Long) {
        val now = System.currentTimeMillis()
        val target = max(timeMs, now + 60_000)
        if (scheduledBackupAt > now && abs(target - scheduledBackupAt) < 60_000) return
        scheduledBackupAt = target
        scheduleAt(ACTION_BACKUP, CODE_BACKUP, target)
    }

    // ------------------------------------------------------------------ notifikasi dan status

    private fun publishState() {
        TripState.distanceM = lastDist
        if (phase != TripState.Phase.SLEEP) {
            TripState.etaAtMs = if (lastEtaSec >= 0) System.currentTimeMillis() + lastEtaSec * 1000 else 0L
        }
        TripState.phase = phase
    }

    private fun createChannels() {
        val nm = getSystemService(NotificationManager::class.java)
        val trip = NotificationChannel(CH_TRIP, "Perjalanan", NotificationManager.IMPORTANCE_LOW)
        trip.setShowBadge(false)
        nm.createNotificationChannel(trip)
        val alarm = NotificationChannel(CH_ALARM, "Alarm tujuan", NotificationManager.IMPORTANCE_HIGH)
        alarm.setSound(null, null)
        alarm.enableVibration(false)
        alarm.lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
        nm.createNotificationChannel(alarm)
    }

    private fun buildTripNotification(): android.app.Notification {
        val t = trip
        val title = "Pilo \u2022 " + (t?.name ?: "Perjalanan")
        val etaAt = TripState.etaAtMs
        val text = if (phase == TripState.Phase.SLEEP) {
            TripState.note
        } else {
            val eta = if (etaAt > 0) Geo.fmtRemaining(max(0L, (etaAt - System.currentTimeMillis()) / 1000)) + " lagi" else "menghitung waktu"
            val dist = if (lastDist >= 0) Geo.fmtDistance(lastDist) else "mencari GPS"
            "$eta \u2022 $dist"
        }
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val stop = PendingIntent.getService(
            this, 40, Intent(this, TripService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CH_TRIP)
            .setSmallIcon(R.drawable.ic_stat_pilo)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(open)
            .addAction(0, "Batalkan", stop)
            .build()
    }

    private fun showForeground() {
        try {
            ServiceCompat.startForeground(
                this, NOTIF_TRIP, buildTripNotification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
            )
        } catch (e: Exception) {
        }
    }

    private fun updateNotification(force: Boolean) {
        val now = System.currentTimeMillis()
        if (!force && now - lastNotifAt < 8_000) return
        lastNotifAt = now
        try {
            getSystemService(NotificationManager::class.java).notify(NOTIF_TRIP, buildTripNotification())
        } catch (e: Exception) {
        }
    }

    private fun fmtClock(ms: Long): String = SimpleDateFormat("HH:mm", Locale("id", "ID")).format(Date(ms))
}
