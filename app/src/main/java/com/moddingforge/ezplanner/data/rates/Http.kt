package com.moddingforge.ezplanner.data.rates

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Any answer but 200. Deliberately without the address, which may contain a key. */
class HttpException(val code: Int) : IOException("HTTP $code")

internal object Http {
    fun get(url: String): String {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 15_000
        conn.readTimeout = 15_000
        conn.setRequestProperty("User-Agent", "EzPlanner")
        try {
            if (conn.responseCode != 200) throw HttpException(conn.responseCode)
            return conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    fun encode(value: String): String = URLEncoder.encode(value, "UTF-8").replace("+", "%20")
}
