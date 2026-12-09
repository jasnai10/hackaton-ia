package pe.pucp.ranchaalerta.model

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Port de app/rancha.py: de los mapas del modelo a la información para el agricultor. */
object RanchaRules {

    data class Hora(
        val lima: LocalDateTime, val t: Double, val rh: Double, val viento: Double,
        val tGfs: Double, val rhGfs: Double, val vientoGfs: Double, val lluvia: Double?,
        val errT: Double, val errRh: Double, val errV: Double, val nivelConf: Double, val ood: Boolean,
    )

    /** nivel: 0 bajo, 1 medio, 2 alto. motivo: 0 poco favorable, 1 cerca del umbral, 2 humedad alta (adaptado), 3 Hutton completo */
    data class Dia(val fecha: LocalDate, val horasRh90: Int, val tmin: Double, val nivel: Int, val motivo: Int)
    data class Ventana(val inicio: LocalDateTime, val fin: LocalDateTime, val confiable: Boolean)

    data class Analisis(
        val fila: Int, val col: Int, val altitud: Int,
        val horas: List<Hora>, val dias: List<Dia>, val ventanas: List<Ventana>,
        val primerRiesgo: LocalDate?, val ventanaAntes: Ventana?,
        val confianza: Int, val oodFrac: Double, val lluviaDisponible: Boolean,
    ) {
        val nivel get() = dias.maxOfOrNull { it.nivel } ?: 0
    }

    private val FMT = DateTimeFormatter.ofPattern("yyyyMMddHH")
    fun aLima(tUtc: String): LocalDateTime = LocalDateTime.parse(tUtc, FMT).minusHours(5)

    private fun bin(meta: Meta, k: String, x: Double): Pair<Int, Double> {
        val c = meta.conf[k] ?: return 1 to 0.0
        val b = c.cortes.count { it <= x }.coerceIn(0, c.error.size - 1)
        return b to c.error[b]
    }

    /** Horas en que el GFS de entrada se aleja de las condiciones de entrenamiento (Mahalanobis). */
    private fun ood(meta: Meta, r: Resultado, h: Int): Boolean {
        val G = 221
        val f = DoubleArray(8)
        for (v in 0 until 4) {
            var s = 0.0; var s2 = 0.0
            for (g in 0 until G) { val x = r.xs[(h * G + g) * 4 + v].toDouble(); s += x; s2 += x * x }
            val m = s / G
            f[v] = m; f[4 + v] = sqrt((s2 / G - m * m).coerceAtLeast(0.0))
        }
        for (i in 0 until 8) f[i] -= meta.oodMu[i]
        var d = 0.0
        for (i in 0 until 8) for (j in 0 until 8) d += f[i] * meta.oodCi[i][j] * f[j]
        return d > meta.oodUmbral
    }

    fun analizar(meta: Meta, r: Resultado, lat: Double, lon: Double, lluvia: DoubleArray?, horas: Int = 72): Analisis? {
        val (fila, col) = meta.celda(lat, lon) ?: return null
        val u = meta.u
        val P = meta.ny * meta.nx; val p = fila * meta.nx + col
        val H = minOf(r.n, horas)
        val hs = (0 until H).map { h ->
            val o = (h * P + p) * 4; val so = (h * P + p) * 3
            val rh = r.y[o].toDouble(); val t = r.y[o + 1] - 273.15; val v = hypot(r.y[o + 2].toDouble(), r.y[o + 3].toDouble()) * 3.6
            val rhG = r.gfs[o].toDouble(); val tG = r.gfs[o + 1] - 273.15; val vG = hypot(r.gfs[o + 2].toDouble(), r.gfs[o + 3].toDouble()) * 3.6
            val (bR, eR) = bin(meta, "RH", r.spread[so].toDouble())
            val (bT, eT) = bin(meta, "T", r.spread[so + 1].toDouble())
            val (bV, eV) = bin(meta, "VIENTO", r.spread[so + 2].toDouble())
            val ll = lluvia?.getOrNull(h)?.takeIf { !it.isNaN() }
            Hora(aLima(r.times[h]), t, rh, v, tG, rhG, vG, ll, eT, eR, eV, (bR + bT + bV) / 3.0, ood(meta, r, h))
        }

        // 1) Condiciones favorables para la rancha, por día (hora de Lima)
        val rhAlta = u.getDouble("rh_alta"); val horasRh = u.getInt("horas_rh"); val tminH = u.getDouble("tmin")
        data class Base(val fecha: LocalDate, val h90: Int, val tmin: Double, val hutton: Boolean, val casi: Boolean)
        val bases = hs.groupBy { it.lima.toLocalDate() }.filter { it.value.size >= 18 }.map { (f, l) ->
            val h90 = l.count { it.rh >= rhAlta }
            val posibles = l.count { it.rh + it.errRh >= rhAlta }
            val tmin = l.minOf { it.t }
            Base(f, h90, tmin, h90 >= horasRh && tmin >= tminH, h90 >= horasRh - 1 || (h90 >= 3 && posibles >= horasRh))
        }.sortedBy { it.fecha }
        val dias = bases.mapIndexed { k, b ->
            val vecino = (k > 0 && bases[k - 1].hutton) || (k + 1 < bases.size && bases[k + 1].hutton)
            when {
                b.hutton && vecino -> Dia(b.fecha, b.h90, b.tmin, 2, 3)
                b.h90 >= horasRh -> Dia(b.fecha, b.h90, b.tmin, 1, 2)
                b.casi -> Dia(b.fecha, b.h90, b.tmin, 1, 1)
                else -> Dia(b.fecha, b.h90, b.tmin, 0, 0)
            }
        }

        // 2) Ventanas meteorológicas para aplicar
        val vMin = u.getDouble("viento_min"); val vMax = u.getDouble("viento_max")
        val tMax = u.getDouble("t_max"); val rhMin = u.getDouble("rh_min")
        val llMm = u.getDouble("lluvia_mm"); val hSin = u.getInt("horas_sin_lluvia")
        val hIni = u.getInt("hora_ini"); val hFin = u.getInt("hora_fin")
        val ok = hs.mapIndexed { k, f ->
            val luz = f.lima.hour in hIni..hFin
            val vientoOk = f.viento in vMin..vMax
            val seguro = f.viento - f.errV / 2 >= vMin && f.viento + f.errV / 2 <= vMax
            val seco: Boolean? = if (lluvia == null) null else {
                hs.subList(k, minOf(hs.size, k + hSin + 1)).mapNotNull { it.lluvia }.all { it < llMm }
            }
            Triple(luz && vientoOk && f.t < tMax && f.rh > rhMin && seco != false, seguro, seco)
        }
        val ventanas = ArrayList<Ventana>()
        var k = 0
        while (k < hs.size) {
            if (ok[k].first) {
                val s = k
                while (k + 1 < hs.size && ok[k + 1].first) k++
                if (k - s + 1 >= 2) ventanas.add(Ventana(hs[s].lima, hs[k].lima.plusHours(1), (s..k).all { ok[it].second }))
            }
            k++
        }

        val primero = dias.firstOrNull { it.nivel > 0 }?.fecha
        val antes = ventanas.firstOrNull { primero == null || !it.inicio.toLocalDate().isAfter(primero) }
        val conf = hs.take(24).map { it.nivelConf }.average().takeIf { !it.isNaN() }?.roundToInt()?.coerceIn(0, 2) ?: 1
        return Analisis(fila, col, meta.dem[p], hs, dias, ventanas, primero, antes, conf,
            hs.count { it.ood }.toDouble() / maxOf(1, hs.size), lluvia != null)
    }
}
