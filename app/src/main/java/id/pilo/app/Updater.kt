package id.pilo.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Pembaruan lewat GitHub Releases. APK baru memakai applicationId dan kunci tanda tangan yang sama,
 * jadi Android memasangnya sebagai pembaruan (menimpa, data tetap, tanpa uninstall).
 */
object Updater {

    fun check(act: Activity, manual: Boolean) {
        val repo = BuildConfig.GITHUB_REPO
        if (repo.isBlank()) {
            if (manual) toast(act, "Repo GitHub belum diatur pada build ini")
            return
        }
        Thread {
            val body = Http.get("https://api.github.com/repos/$repo/releases/latest", "application/vnd.github+json")
            if (body == null) {
                if (manual) toast(act, "Tidak bisa memeriksa pembaruan (repo private atau tidak ada internet)")
                return@Thread
            }
            try {
                val o = JSONObject(body)
                val remote = o.optString("tag_name").trim().removePrefix("v").toIntOrNull() ?: 0
                if (remote > BuildConfig.VERSION_CODE) {
                    var url: String? = null
                    val assets = o.optJSONArray("assets")
                    if (assets != null) {
                        for (i in 0 until assets.length()) {
                            val a = assets.getJSONObject(i)
                            if (a.optString("name").endsWith(".apk")) {
                                url = a.optString("browser_download_url")
                                break
                            }
                        }
                    }
                    if (url != null) {
                        val apkUrl: String = url
                        act.runOnUiThread {
                            AlertDialog.Builder(act)
                                .setTitle("Pembaruan tersedia")
                                .setMessage("Versi 1.$remote siap dipasang. Pembaruan akan menimpa aplikasi lama, data tetap aman.")
                                .setPositiveButton("Perbarui") { _, _ -> downloadAndInstall(act, apkUrl) }
                                .setNegativeButton("Nanti", null)
                                .show()
                        }
                    } else if (manual) {
                        toast(act, "Rilis baru ada, tetapi file APK tidak ditemukan")
                    }
                } else if (manual) {
                    toast(act, "Sudah versi terbaru")
                }
            } catch (e: Exception) {
                if (manual) toast(act, "Gagal membaca info pembaruan")
            }
        }.start()
    }

    private fun downloadAndInstall(act: Activity, url: String) {
        if (!act.packageManager.canRequestPackageInstalls()) {
            toast(act, "Izinkan Pilo memasang aplikasi, lalu tekan Perbarui lagi")
            try {
                act.startActivity(
                    Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + act.packageName))
                )
            } catch (e: Exception) {
            }
            return
        }
        toast(act, "Mengunduh pembaruan...")
        Thread {
            try {
                val f = File(act.cacheDir, "updates/Pilo.apk")
                f.parentFile?.mkdirs()
                val c = URL(url).openConnection() as HttpURLConnection
                c.connectTimeout = 20000
                c.readTimeout = 60000
                c.setRequestProperty("User-Agent", "Pilo/1.0")
                if (c.responseCode != 200) {
                    toast(act, "Gagal mengunduh (kode ${c.responseCode})")
                    return@Thread
                }
                c.inputStream.use { input -> f.outputStream().use { out -> input.copyTo(out) } }
                act.runOnUiThread {
                    val uri = FileProvider.getUriForFile(act, act.packageName + ".fileprovider", f)
                    val i = Intent(Intent.ACTION_VIEW)
                        .setDataAndType(uri, "application/vnd.android.package-archive")
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                    act.startActivity(i)
                }
            } catch (e: Exception) {
                toast(act, "Gagal mengunduh pembaruan")
            }
        }.start()
    }

    private fun toast(act: Activity, msg: String) {
        act.runOnUiThread { Toast.makeText(act, msg, Toast.LENGTH_LONG).show() }
    }
}
