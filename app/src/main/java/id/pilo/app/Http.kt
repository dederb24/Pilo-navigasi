package id.pilo.app

import java.net.HttpURLConnection
import java.net.URL

object Http {
    /** GET sederhana. Mengembalikan null bila gagal atau status bukan 200. Panggil dari thread latar. */
    fun get(url: String, accept: String = "application/json"): String? {
        return try {
            val c = URL(url).openConnection() as HttpURLConnection
            c.connectTimeout = 15000
            c.readTimeout = 20000
            c.setRequestProperty("User-Agent", "Pilo/1.0 (Android; aplikasi pribadi)")
            c.setRequestProperty("Accept", accept)
            if (c.responseCode != 200) {
                null
            } else {
                c.inputStream.bufferedReader().use { it.readText() }
            }
        } catch (e: Exception) {
            null
        }
    }
}
