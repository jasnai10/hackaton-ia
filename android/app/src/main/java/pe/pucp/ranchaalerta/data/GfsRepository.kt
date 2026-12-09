package pe.pucp.ranchaalerta.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.cos
import kotlin.math.sin

/**
 * Serie del GFS en el formato del input X del reto.
 * x[((t*17 + fila)*13 + col)*4 + v], v = RH (%), T (K), U, V (m/s); fila 0 = norte.
 * times: "yyyyMMddHH" en UTC.
 */
class GfsSerie(val times: List<String>, val x: FloatArray) {
    val n get() = times.size
}

/** Port de app/gfs_forecast.py (oficial del reto) + lluvia + demos sin internet. */
object GfsRepository {
    const val PASADO = 26          // horas pasadas: contexto para t-24, t-2 y t-1
    const val FUTURO = 76
    private const val API = "https://api.open-meteo.com/v1/forecast"
    private val LATS = DoubleArray(17) { -7.25 - 0.25 * it }
    private val LONS = DoubleArray(13) { -79.0 + 0.25 * it }

    private fun get(url: String): String {
        var espera = 10_000L
        repeat(5) { intento ->
            val con = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 30_000; readTimeout = 60_000
            }
            try {
                val code = con.responseCode
                if (code == 200) return con.inputStream.bufferedReader().use { it.readText() }
                if (code != 429 || intento == 4) throw RuntimeException("Open-Meteo respondió $code")
            } finally {
                con.disconnect()
            }
            Thread.sleep(espera); espera *= 2
        }
        throw RuntimeException("Open-Meteo no respondió")
    }

    private fun tiempo(s: String) = s.replace("-", "").replace("T", "").take(10)

    /** Descarga el GFS actual de las 221 celdas (17×13) en bloques de 50 puntos. */
    suspend fun descargar(): GfsSerie = withContext(Dispatchers.IO) {
        val pts = ArrayList<Pair<Int, Int>>()
        for (r in 0 until 17) for (c in 0 until 13) pts.add(r to c)
        var times: List<String>? = null
        val series = HashMap<Int, Array<DoubleArray>>()      // índice r*13+c → [var][t]
        for (ini in pts.indices step 50) {
            val sub = pts.subList(ini, minOf(ini + 50, pts.size))
            val url = API + "?latitude=" + sub.joinToString(",") { LATS[it.first].toString() } +
                "&longitude=" + sub.joinToString(",") { LONS[it.second].toString() } +
                "&hourly=temperature_2m,relative_humidity_2m,wind_speed_10m,wind_direction_10m" +
                "&models=gfs_global&wind_speed_unit=ms&timezone=GMT&past_hours=$PASADO&forecast_hours=$FUTURO"
            val body = get(url).trim()
            val lista: List<JSONObject> = if (body.startsWith("[")) JSONArray(body).let { a -> List(a.length()) { a.getJSONObject(it) } }
            else listOf(JSONObject(body))
            if (lista.size != sub.size) throw RuntimeException("Respuesta incompleta de Open-Meteo")
            for ((p, js) in sub.zip(lista)) {
                val h = js.getJSONObject("hourly")
                val tt = h.getJSONArray("time")
                if (times == null) times = List(tt.length()) { tiempo(tt.getString(it)) }
                fun col(k: String) = h.getJSONArray(k).let { a -> DoubleArray(a.length()) { if (a.isNull(it)) Double.NaN else a.getDouble(it) } }
                val rh = col("relative_humidity_2m"); val t = col("temperature_2m")
                val ws = col("wind_speed_10m"); val wd = col("wind_direction_10m")
                val u = DoubleArray(ws.size) { -ws[it] * sin(Math.toRadians(wd[it])) }
                val v = DoubleArray(ws.size) { -ws[it] * cos(Math.toRadians(wd[it])) }
                series[p.first * 13 + p.second] = arrayOf(rh, DoubleArray(t.size) { t[it] + 273.15 }, u, v)
            }
        }
        val tAll = times ?: throw RuntimeException("Sin datos del GFS")
        // Horas incompletas (a veces al final del pronóstico): se descartan, como en gfs_forecast.py
        val ok = tAll.indices.filter { t -> series.values.all { s -> (0 until 4).all { v -> !s[v][t].isNaN() } } }
        val x = FloatArray(ok.size * 221 * 4)
        ok.forEachIndexed { ti, t ->
            for (g in 0 until 221) {
                val s = series[g]!!
                for (v in 0 until 4) x[(ti * 221 + g) * 4 + v] = s[v][t].toFloat()
            }
        }
        GfsSerie(ok.map { tAll[it] }, x)
    }

    /** Lluvia horaria del GFS en el punto de la chacra (mm). Null si no hay conexión. */
    suspend fun lluvia(lat: Double, lon: Double, times: List<String>): DoubleArray? = withContext(Dispatchers.IO) {
        try {
            val url = "$API?latitude=$lat&longitude=$lon&hourly=precipitation&models=gfs_global&timezone=GMT" +
                "&past_hours=$PASADO&forecast_hours=$FUTURO"
            val h = JSONObject(get(url)).getJSONObject("hourly")
            val tt = h.getJSONArray("time"); val pp = h.getJSONArray("precipitation")
            val m = HashMap<String, Double>()
            for (i in 0 until tt.length()) if (!pp.isNull(i)) m[tiempo(tt.getString(i))] = pp.getDouble(i)
            DoubleArray(times.size) { m[times[it]] ?: Double.NaN }
        } catch (e: Exception) {
            null
        }
    }

    /** Demo sin internet: serie del GFS oficial del reto guardada en assets/demo_<fecha>.bin. */
    fun demo(ctx: Context, fecha: String): GfsSerie {
        ctx.assets.open("demo_$fecha.bin").use { ins ->
            val bytes = ins.readBytes()
            val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            val n = bb.int; bb.int
            val tb = ByteArray(n * 10); bb.get(tb)
            val s = String(tb, Charsets.US_ASCII)
            val times = List(n) { s.substring(it * 10, it * 10 + 10) }
            val x = FloatArray(n * 221 * 4); bb.asFloatBuffer().get(x)
            return GfsSerie(times, x)
        }
    }

    val DEMOS = listOf("2024-03-05", "2024-07-10")
}
