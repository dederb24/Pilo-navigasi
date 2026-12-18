package id.pilo.app

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import org.osmdroid.config.Configuration
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.TilesOverlay
import java.io.File
import java.net.URLEncoder
import java.util.Calendar
import kotlin.math.max
import kotlin.math.min

class MainActivity : Activity() {

    private val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
    private val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

    private lateinit var map: MapView
    private var marker: Marker? = null
    private var destLat = Double.NaN
    private var destLon = Double.NaN
    private var destName = ""

    private lateinit var setupView: LinearLayout
    private lateinit var tripView: LinearLayout
    private lateinit var tvDest: TextView
    private lateinit var etSearch: EditText
    private lateinit var etEarlyKm: EditText
    private lateinit var etEarlyMin: EditText
    private lateinit var etFinalKm: EditText
    private lateinit var etFinalMin: EditText
    private lateinit var swEco: Switch

    private lateinit var tvTripDest: TextView
    private lateinit var tvEta: TextView
    private lateinit var tvEtaUnit: TextView
    private lateinit var tvDistance: TextView
    private lateinit var tvNote: TextView

    private val ui = Handler(Looper.getMainLooper())
    private val ticker = object : Runnable {
        override fun run() {
            refreshTrip()
            ui.postDelayed(this, 1000)
        }
    }
    private var pendingStart = false

    private fun dp(v: Int) = Ui.dp(this, v)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val base = File(cacheDir, "osmdroid")
        Configuration.getInstance().apply {
            load(applicationContext, getSharedPreferences("osmdroid", Context.MODE_PRIVATE))
            userAgentValue = packageName
            osmdroidBasePath = base
            osmdroidTileCache = File(base, "tiles")
        }

        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        setContentView(buildUi())
        if (hasLocation()) centerOnMe()
        Updater.check(this, false)
    }

    override fun onResume() {
        super.onResume()
        map.onResume()
        ui.post(ticker)
    }

    override fun onPause() {
        ui.removeCallbacks(ticker)
        map.onPause()
        super.onPause()
    }

    override fun onDestroy() {
        map.onDetach()
        super.onDestroy()
    }

    // ------------------------------------------------------------------ tampilan

    private fun lp(w: Int = MATCH, h: Int = WRAP, top: Int = 0): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(w, h).apply { topMargin = dp(top) }

    private fun buildUi(): View {
        val root = ScrollView(this).apply {
            setBackgroundColor(Ui.BG)
            isFillViewport = true
        }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(32), dp(20), dp(28))
        }
        root.addView(col, FrameLayout.LayoutParams(MATCH, WRAP))

        // ---- Tampilan persiapan ----
        setupView = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(setupView, lp())

        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val sapa = when {
            hour < 11 -> "Selamat pagi"
            hour < 15 -> "Selamat siang"
            hour < 18 -> "Selamat sore"
            else -> "Selamat malam"
        }
        setupView.addView(Ui.text(this, sapa, 16f, Ui.MUTED))
        setupView.addView(Ui.text(this, "Mau turun\ndi mana?", 40f, Ui.BLACK, true).apply {
            setLineSpacing(0f, 0.95f)
        }, lp(top = 4))

        // Pencarian
        val searchRow = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        etSearch = EditText(this).apply {
            hint = "Cari stasiun, halte, atau alamat"
            setSingleLine(true)
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            textSize = 16f
            background = Ui.round(Ui.GREY, 26, this@MainActivity)
            setPadding(dp(18), dp(14), dp(18), dp(14))
            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                    doSearch()
                    true
                } else false
            }
        }
        searchRow.addView(etSearch, LinearLayout.LayoutParams(0, WRAP, 1f))
        val btnSearch = Ui.button(this, "Cari", Ui.BLACK, Color.WHITE).apply {
            minimumHeight = dp(52)
            setOnClickListener { doSearch() }
        }
        searchRow.addView(btnSearch, LinearLayout.LayoutParams(WRAP, dp(52)).apply { leftMargin = dp(8) })
        setupView.addView(searchRow, lp(top = 18))

        // Peta
        val mapCard = FrameLayout(this).apply {
            background = Ui.round(Ui.BLACK, 28, this@MainActivity)
            clipToOutline = true
            outlineProvider = ViewOutlineProvider.BACKGROUND
        }
        map = MapView(this).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
            controller.setZoom(11.0)
            controller.setCenter(GeoPoint(-6.2, 106.8166))
            overlayManager.tilesOverlay.setColorFilter(TilesOverlay.INVERT_COLORS)
            overlays.add(MapEventsOverlay(object : MapEventsReceiver {
                override fun singleTapConfirmedHelper(p: GeoPoint?): Boolean {
                    if (p != null) pickPoint(p)
                    return true
                }

                override fun longPressHelper(p: GeoPoint?): Boolean {
                    if (p != null) pickPoint(p)
                    return true
                }
            }))
            setOnTouchListener { v, ev ->
                if (ev.action == MotionEvent.ACTION_DOWN || ev.action == MotionEvent.ACTION_MOVE) {
                    v.parent.requestDisallowInterceptTouchEvent(true)
                }
                false
            }
        }
        mapCard.addView(map, FrameLayout.LayoutParams(MATCH, MATCH))
        setupView.addView(mapCard, lp(h = dp(300), top = 14))

        tvDest = Ui.text(this, "Ketuk peta atau cari untuk memilih tujuan", 15f, Ui.BLACK, true).apply {
            background = Ui.round(Ui.GREY, 20, this@MainActivity)
            setPadding(dp(16), dp(12), dp(16), dp(12))
        }
        setupView.addView(tvDest, lp(top = 12))

        // Kartu alarm
        val alarmCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.round(Color.WHITE, 26, this@MainActivity)
            setPadding(dp(18), dp(16), dp(18), dp(16))
        }
        alarmCard.addView(Ui.text(this, "Alarm", 20f, Ui.BLACK, true))
        alarmCard.addView(Ui.text(this, "Berbunyi saat salah satu syarat tercapai: jarak atau waktu.", 13f, Ui.MUTED), lp(top = 2))

        alarmCard.addView(Ui.text(this, "Tahap 1 \u00b7 Bangunkan saya", 15f, Ui.BLACK, true), lp(top = 14))
        etEarlyKm = numEdit("3", true)
        etEarlyMin = numEdit("10", false)
        alarmCard.addView(alarmRow(etEarlyKm, etEarlyMin), lp(top = 6))

        alarmCard.addView(Ui.text(this, "Tahap 2 \u00b7 Siap-siap turun", 15f, Ui.BLACK, true), lp(top = 14))
        etFinalKm = numEdit("1", true)
        etFinalMin = numEdit("3", false)
        alarmCard.addView(alarmRow(etFinalKm, etFinalMin), lp(top = 6))

        alarmCard.addView(Ui.text(this, "Isi 0 pada tahap 1 bila tidak ingin alarm awal.", 12f, Ui.MUTED), lp(top = 8))

        swEco = Switch(this).apply {
            text = "Mode hemat baterai"
            textSize = 16f
            isChecked = true
        }
        alarmCard.addView(swEco, lp(top = 14))
        alarmCard.addView(
            Ui.text(this, "GPS dimatikan setelah 10 menit pertama lalu aktif lagi 30-60 menit sebelum tiba.", 12f, Ui.MUTED),
            lp(top = 2)
        )
        setupView.addView(alarmCard, lp(top = 14))

        val btnStart = Ui.button(this, "Mulai perjalanan  \u2192", Ui.LIME, Ui.BLACK).apply {
            textSize = 19f
            setOnClickListener { onStartClicked() }
        }
        setupView.addView(btnStart, lp(h = dp(64), top = 16))

        val footer = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        footer.addView(Ui.text(this, "Pilo " + BuildConfig.VERSION_NAME, 12f, Ui.MUTED), LinearLayout.LayoutParams(0, WRAP, 1f))
        footer.addView(Ui.text(this, "Periksa pembaruan", 13f, Ui.BLACK, true).apply {
            setPadding(dp(8), dp(8), dp(8), dp(8))
            setOnClickListener { Updater.check(this@MainActivity, true) }
        })
        setupView.addView(footer, lp(top = 10))

        // ---- Tampilan perjalanan berjalan ----
        tripView = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        col.addView(tripView, lp())

        tripView.addView(Ui.text(this, "Perjalanan aktif", 16f, Ui.MUTED))
        tripView.addView(Ui.text(this, "Tidur saja,\nPilo yang jaga.", 36f, Ui.BLACK, true).apply {
            setLineSpacing(0f, 0.95f)
        }, lp(top = 4))

        val tripCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.round(Ui.BLACK, 32, this@MainActivity)
            setPadding(dp(24), dp(24), dp(24), dp(24))
        }
        tripCard.addView(Ui.text(this, "MENUJU", 12f, Ui.LIME, true))
        tvTripDest = Ui.text(this, "", 22f, Color.WHITE, true)
        tripCard.addView(tvTripDest, lp(top = 2))
        tvEta = Ui.text(this, "-", 84f, Ui.LIME, true)
        tripCard.addView(tvEta, lp(top = 18))
        tvEtaUnit = Ui.text(this, "memperkirakan", 18f, Color.WHITE, true)
        tripCard.addView(tvEtaUnit)
        tvDistance = Ui.text(this, "", 20f, Color.WHITE, true)
        tripCard.addView(tvDistance, lp(top = 14))
        tvNote = Ui.text(this, "", 13f, Color.parseColor("#B5B5B5"))
        tripCard.addView(tvNote, lp(top = 10))
        tripView.addView(tripCard, lp(top = 18))

        val btnEnd = Ui.button(this, "Sudah turun / Batalkan", Color.WHITE, Ui.BLACK).apply {
            setOnClickListener {
                startService(Intent(this@MainActivity, TripService::class.java).setAction(TripService.ACTION_STOP))
            }
        }
        tripView.addView(btnEnd, lp(h = dp(60), top = 16))

        return root
    }

    private fun numEdit(default: String, decimal: Boolean): EditText = EditText(this).apply {
        setText(default)
        inputType = if (decimal) InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        else InputType.TYPE_CLASS_NUMBER
        gravity = Gravity.CENTER
        textSize = 18f
        typeface = Typeface.DEFAULT_BOLD
        background = Ui.round(Ui.GREY, 14, this@MainActivity)
        setPadding(dp(8), dp(10), dp(8), dp(10))
        minimumWidth = dp(64)
    }

    private fun alarmRow(km: EditText, min: EditText): LinearLayout = LinearLayout(this).apply {
        gravity = Gravity.CENTER_VERTICAL
        addView(km, LinearLayout.LayoutParams(dp(72), WRAP))
        addView(Ui.text(this@MainActivity, " km atau ", 15f, Ui.MUTED))
        addView(min, LinearLayout.LayoutParams(dp(72), WRAP))
        addView(Ui.text(this@MainActivity, " menit lagi", 15f, Ui.MUTED))
    }

    private fun refreshTrip() {
        val active = TripState.phase != TripState.Phase.IDLE
        setupView.visibility = if (active) View.GONE else View.VISIBLE
        tripView.visibility = if (active) View.VISIBLE else View.GONE
        if (!active) return

        tvTripDest.text = TripState.destName
        val dist = TripState.distanceM
        tvDistance.text = if (dist >= 0) Geo.fmtDistance(dist) + " dari tujuan" else "mencari sinyal GPS..."
        tvNote.text = TripState.note

        val etaAt = TripState.etaAtMs
        if (etaAt > 0) {
            val rem = max(0L, (etaAt - System.currentTimeMillis()) / 1000)
            if (rem >= 3600) {
                val m = (rem + 59) / 60
                tvEta.text = String.format("%d:%02d", m / 60, m % 60)
                tvEtaUnit.text = "jam lagi"
            } else {
                tvEta.text = ((rem + 59) / 60).toString()
                tvEtaUnit.text = "menit lagi"
            }
        } else {
            tvEta.text = "-"
            tvEtaUnit.text = "memperkirakan waktu"
        }
    }

    // ------------------------------------------------------------------ tujuan

    private fun pickPoint(p: GeoPoint) {
        setDest(p.latitude, p.longitude, "Titik di peta", false)
        Thread {
            val body = Http.get(
                "https://nominatim.openstreetmap.org/reverse?format=json&zoom=17&lat=${p.latitude}&lon=${p.longitude}"
            ) ?: return@Thread
            try {
                val name = shortName(JSONObject(body).optString("display_name"))
                if (name.isNotBlank()) {
                    runOnUiThread {
                        if (destLat == p.latitude && destLon == p.longitude) {
                            setDest(p.latitude, p.longitude, name, false)
                        }
                    }
                }
            } catch (e: Exception) {
            }
        }.start()
    }

    private fun shortName(full: String): String = full.split(",").map { it.trim() }.take(2).joinToString(", ")

    private fun setDest(lat: Double, lon: Double, name: String, animate: Boolean) {
        destLat = lat
        destLon = lon
        destName = name
        marker?.let { map.overlays.remove(it) }
        val m = Marker(map).apply {
            position = GeoPoint(lat, lon)
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
            title = name
        }
        marker = m
        map.overlays.add(m)
        map.invalidate()
        tvDest.text = "Tujuan: $name"
        if (animate) {
            map.controller.setZoom(14.0)
            map.controller.animateTo(GeoPoint(lat, lon))
        }
    }

    private fun doSearch() {
        val q = etSearch.text.toString().trim()
        if (q.isEmpty()) return
        (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager)
            .hideSoftInputFromWindow(etSearch.windowToken, 0)
        Toast.makeText(this, "Mencari...", Toast.LENGTH_SHORT).show()
        Thread {
            val body = Http.get(
                "https://nominatim.openstreetmap.org/search?format=json&limit=6&countrycodes=id&q=" +
                    URLEncoder.encode(q, "UTF-8")
            )
            runOnUiThread {
                if (body == null) {
                    Toast.makeText(this, "Pencarian gagal, periksa internet", Toast.LENGTH_LONG).show()
                    return@runOnUiThread
                }
                try {
                    val arr = JSONArray(body)
                    if (arr.length() == 0) {
                        Toast.makeText(this, "Tidak ditemukan. Coba kata lain atau ketuk peta.", Toast.LENGTH_LONG).show()
                        return@runOnUiThread
                    }
                    val names = ArrayList<String>()
                    val lats = ArrayList<Double>()
                    val lons = ArrayList<Double>()
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        names.add(o.optString("display_name"))
                        lats.add(o.getString("lat").toDouble())
                        lons.add(o.getString("lon").toDouble())
                    }
                    AlertDialog.Builder(this)
                        .setTitle("Pilih tujuan")
                        .setItems(names.toTypedArray()) { _, which ->
                            setDest(lats[which], lons[which], shortName(names[which]), true)
                        }
                        .show()
                } catch (e: Exception) {
                    Toast.makeText(this, "Hasil pencarian tidak terbaca", Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    // ------------------------------------------------------------------ mulai perjalanan

    private fun hasLocation(): Boolean =
        checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun onStartClicked() {
        if (destLat.isNaN()) {
            Toast.makeText(this, "Pilih tujuan dulu: cari atau ketuk peta", Toast.LENGTH_LONG).show()
            return
        }
        if (!hasLocation()) {
            pendingStart = true
            val perms = mutableListOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION
            )
            if (Build.VERSION.SDK_INT >= 33) perms.add(Manifest.permission.POST_NOTIFICATIONS)
            requestPermissions(perms.toTypedArray(), 1)
            return
        }
        proceedStart()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (hasLocation()) {
            centerOnMe()
            if (pendingStart) {
                pendingStart = false
                proceedStart()
            }
        } else {
            pendingStart = false
            Toast.makeText(this, "Izin lokasi diperlukan agar alarm bisa bekerja", Toast.LENGTH_LONG).show()
        }
    }

    private fun parseNum(et: EditText, def: Double): Double =
        et.text.toString().trim().replace(',', '.').toDoubleOrNull()?.takeIf { it >= 0 } ?: def

    private fun proceedStart() {
        val earlyKm0 = parseNum(etEarlyKm, 3.0)
        val earlyMin0 = parseNum(etEarlyMin, 10.0).toInt()
        val finalKm0 = parseNum(etFinalKm, 1.0)
        val finalMin0 = parseNum(etFinalMin, 3.0).toInt()
        // Tahap 1 selalu lebih awal dari tahap 2.
        val earlyKm = max(earlyKm0, finalKm0)
        val earlyMin = if (earlyMin0 == 0) 0 else max(earlyMin0, finalMin0)
        val finalKm = min(earlyKm0, finalKm0)
        val finalMin = min(earlyMin0.takeIf { it > 0 } ?: finalMin0, finalMin0)

        val trip = Trip(
            name = destName,
            lat = destLat,
            lon = destLon,
            earlyKm = earlyKm,
            earlyMin = earlyMin,
            finalKm = finalKm,
            finalMin = finalMin,
            eco = swEco.isChecked,
            startedAt = System.currentTimeMillis()
        )
        TripService.start(this, trip)
        askExtras()
    }

    private fun askExtras() {
        try {
            val prefs = getSharedPreferences("pilo_ui", Context.MODE_PRIVATE)
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            if (!pm.isIgnoringBatteryOptimizations(packageName) && !prefs.getBoolean("asked_batt", false)) {
                prefs.edit().putBoolean("asked_batt", true).apply()
                AlertDialog.Builder(this)
                    .setTitle("Agar alarm tidak dimatikan sistem")
                    .setMessage("Izinkan Pilo berjalan tanpa pembatasan baterai. Ini penting supaya alarm tetap bunyi saat Anda tidur.")
                    .setPositiveButton("Izinkan") { _, _ ->
                        try {
                            startActivity(
                                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
                                    .setData(Uri.parse("package:$packageName"))
                            )
                        } catch (e: Exception) {
                        }
                    }
                    .setNegativeButton("Lewati", null)
                    .show()
                return
            }
            if (Build.VERSION.SDK_INT >= 34) {
                val nm = getSystemService(NotificationManager::class.java)
                if (!nm.canUseFullScreenIntent() && !prefs.getBoolean("asked_fsi", false)) {
                    prefs.edit().putBoolean("asked_fsi", true).apply()
                    startActivity(
                        Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:$packageName"))
                    )
                }
            }
        } catch (e: Exception) {
        }
    }

    @Suppress("MissingPermission")
    private fun centerOnMe() {
        try {
            val lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
            val loc = lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                ?: lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
            if (loc != null) {
                map.controller.setZoom(13.0)
                map.controller.setCenter(GeoPoint(loc.latitude, loc.longitude))
            }
        } catch (e: Exception) {
        }
    }
}
