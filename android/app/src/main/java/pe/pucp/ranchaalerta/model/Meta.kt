package pe.pucp.ranchaalerta.model

import android.content.Context
import org.json.JSONObject
import kotlin.math.abs

/** Datos fijos que acompañan al modelo (assets/meta.json, generado por tools/exportar_onnx.py). */
class Meta(ctx: Context) {
    data class Lugar(val nombre: String, val lat: Double, val lon: Double)
    data class Conf(val cortes: DoubleArray, val error: DoubleArray)

    val ny: Int
    val nx: Int
    val lats: DoubleArray          // 70, de sur a norte (fila 0 = sur)
    val lons: DoubleArray          // 35, de oeste a este
    val dem: IntArray              // 70*35, altitud en m (fila 0 = sur)
    val gfsLats: DoubleArray       // 17, de norte a sur (fila 0 = norte)
    val gfsLons: DoubleArray       // 13, de oeste a este
    val conf: Map<String, Conf>
    val oodMu: DoubleArray
    val oodCi: Array<DoubleArray>
    val oodUmbral: Double
    val lugares: List<Lugar>
    val version: String
    val redes: Int
    val u: JSONObject              // umbrales de las reglas (mismos que app/rancha.py)

    init {
        val txt = ctx.assets.open("meta.json").bufferedReader().use { it.readText() }
        val j = JSONObject(txt)
        fun arr(k: String) = j.getJSONArray(k).let { a -> DoubleArray(a.length()) { a.getDouble(it) } }
        ny = j.getInt("ny"); nx = j.getInt("nx")
        lats = arr("wrf_lats"); lons = arr("wrf_lons")
        dem = j.getJSONArray("dem").let { a -> IntArray(a.length()) { a.getInt(it) } }
        gfsLats = arr("gfs_lats"); gfsLons = arr("gfs_lons")
        val c = j.getJSONObject("confianza")
        conf = c.keys().asSequence().associateWith { k ->
            val o = c.getJSONObject(k)
            Conf(o.getJSONArray("cortes").let { a -> DoubleArray(a.length()) { a.getDouble(it) } },
                o.getJSONArray("error_medio").let { a -> DoubleArray(a.length()) { a.getDouble(it) } })
        }
        val o = j.getJSONObject("ood")
        oodMu = o.getJSONArray("media").let { a -> DoubleArray(a.length()) { a.getDouble(it) } }
        oodCi = o.getJSONArray("cov_inv").let { a ->
            Array(a.length()) { r -> a.getJSONArray(r).let { b -> DoubleArray(b.length()) { b.getDouble(it) } } }
        }
        oodUmbral = o.getDouble("umbral")
        lugares = j.getJSONArray("lugares").let { a ->
            List(a.length()) { a.getJSONObject(it).let { l -> Lugar(l.getString("nombre"), l.getDouble("lat"), l.getDouble("lon")) } }
        }
        version = j.optString("version", "")
        redes = j.optInt("redes", 0)
        u = j.getJSONObject("umbrales")
    }

    /** Celda de 3 km más cercana (fila, columna) o null si está fuera de la zona del modelo. */
    fun celda(lat: Double, lon: Double): Pair<Int, Int>? {
        if (lat < lats.first() - 0.02 || lat > lats.last() + 0.02 || lon < lons.first() - 0.02 || lon > lons.last() + 0.02) return null
        val i = lats.indices.minByOrNull { abs(lats[it] - lat) }!!
        val k = lons.indices.minByOrNull { abs(lons[it] - lon) }!!
        return i to k
    }

    /** Celda GFS (27 km) más cercana a cada celda de 3 km, para dibujar el GFS "tal cual". */
    val gfsDeCelda: IntArray by lazy {
        IntArray(ny * nx) { p ->
            val i = p / nx; val k = p % nx
            val r = gfsLats.indices.minByOrNull { abs(gfsLats[it] - lats[i]) }!!
            val c = gfsLons.indices.minByOrNull { abs(gfsLons[it] - lons[k]) }!!
            r * gfsLons.size + c
        }
    }
}
