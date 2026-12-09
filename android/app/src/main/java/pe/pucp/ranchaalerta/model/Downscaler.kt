package pe.pucp.ranchaalerta.model

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import pe.pucp.ranchaalerta.data.GfsRepository
import pe.pucp.ranchaalerta.data.GfsSerie
import java.io.File
import java.nio.FloatBuffer

/**
 * Resultado del modelo para las horas de pronóstico (desde la hora actual).
 * y[(h*P + p)*4 + v], gfs igual, spread[(h*P + p)*3 + k]; p = fila*nx + col (fila 0 = sur).
 * xs: el GFS de entrada de esas mismas horas (17×13×4 por hora), para el mapa "GFS 27 km".
 */
class Resultado(val times: List<String>, val y: FloatArray, val gfs: FloatArray, val spread: FloatArray, val xs: FloatArray) {
    val n get() = times.size
}

/**
 * Corre EN EL CELULAR el mismo modelo de Kaggle, exportado a assets/rancha3km.onnx
 * (features + 9 redes + ensamble + corrección de sesgo; verificado contra PyTorch).
 */
class Downscaler(private val ctx: Context) {
    private val env = OrtEnvironment.getEnvironment()
    private val session: OrtSession

    init {
        // Se copia el modelo a almacenamiento interno una vez: ONNX Runtime lo lee desde archivo sin duplicarlo en memoria.
        val f = File(ctx.filesDir, "rancha3km.onnx")
        val tam = ctx.assets.openFd("rancha3km.onnx").use { it.length }
        if (!f.exists() || f.length() != tam) {
            ctx.assets.open("rancha3km.onnx").use { i -> f.outputStream().use { o -> i.copyTo(o, 1 shl 20) } }
        }
        val opts = OrtSession.SessionOptions().apply {
            setIntraOpNumThreads(Runtime.getRuntime().availableProcessors().coerceIn(1, 4))
            setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
        }
        session = env.createSession(f.absolutePath, opts)
    }

    /** Corre el modelo sobre las horas de pronóstico de la serie. onProgreso recibe 0..1. */
    fun correr(serie: GfsSerie, horas: Int = 72, lote: Int = 4, onProgreso: (Float) -> Unit = {}): Resultado {
        val n = serie.n
        val ini = if (n > GfsRepository.PASADO + 6) GfsRepository.PASADO else 0
        val idx = (ini until minOf(n, ini + horas)).toList()
        val H = idx.size
        val P = 70 * 35; val G = 17 * 13 * 4
        val y = FloatArray(H * P * 4); val g = FloatArray(H * P * 4); val s = FloatArray(H * P * 3); val xs = FloatArray(H * G)
        // Lags con el mismo respaldo que en el entrenamiento (si falta la hora, la más cercana hacia t)
        val lags = intArrayOf(-24, -2, -1, 0, 1, 2)
        var hecho = 0
        for (b0 in 0 until H step lote) {
            val b = minOf(lote, H - b0)
            val xb = FloatBuffer.allocate(b * 6 * G)
            val hb = FloatBuffer.allocate(b)
            for (j in 0 until b) {
                val i = idx[b0 + j]
                for (l in lags) {
                    val src = (i + l).coerceIn(0, n - 1)
                    xb.put(serie.x, src * G, G)
                }
                hb.put(serie.times[i].substring(8, 10).toFloat())
                System.arraycopy(serie.x, i * G, xs, (b0 + j) * G, G)
            }
            xb.rewind(); hb.rewind()
            OnnxTensor.createTensor(env, xb, longArrayOf(b.toLong(), 6, 17, 13, 4)).use { tx ->
                OnnxTensor.createTensor(env, hb, longArrayOf(b.toLong())).use { th ->
                    session.run(mapOf("x" to tx, "hora" to th)).use { out ->
                        (out.get("y").get() as OnnxTensor).floatBuffer.get(y, b0 * P * 4, b * P * 4)
                        (out.get("gfs").get() as OnnxTensor).floatBuffer.get(g, b0 * P * 4, b * P * 4)
                        (out.get("spread").get() as OnnxTensor).floatBuffer.get(s, b0 * P * 3, b * P * 3)
                    }
                }
            }
            hecho += b
            onProgreso(hecho.toFloat() / H)
        }
        return Resultado(idx.map { serie.times[it] }, y, g, s, xs)
    }
}
