package id.pilo.app

import java.net.HttpURLConnection
import java.net.URL

object Http {
    /** POST JSON dengan header tambahan. Mengembalikan null bila gagal atau status bukan 200. */
    fun post(url: String, json: String, headers: Map<String, String>): String? {
        return try {
            val c = URL(url).openConnection() as HttpURLConnection
            c.requestMethod = "POST"
            c.doOutput = true
            c.connectTimeout = 15000
            c.readTimeout = 20000
            c.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            for ((k, v) in headers) c.setRequestProperty(k, v)
            c.outputStream.use { it.write(json.toByteArray(Charsets.UTF_8)) }
            if (c.responseCode != 200) null else c.inputStream.bufferedReader().use { it.readText() }
        } catch (e: Exception) {
            null
        }
    }

    /** Mengikuti pengalihan (mis. tautan pendek maps.app.goo.gl) dan mengembalikan alamat akhirnya. */
    fun finalUrl(url: String): String? {
        return try {
            val c = URL(url).openConnection() as HttpURLConnection
            c.connectTimeout = 15000
            c.readTimeout = 20000
            c.instanceFollowRedirects = true
            c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36")
            c.responseCode
            val u = c.url.toString()
            c.disconnect()
            u
        } catch (e: Exception) {
            null
        }
    }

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
