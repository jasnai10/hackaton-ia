package pe.pucp.ranchaalerta.ui

import android.app.Application
import android.content.Context
import android.speech.tts.TextToSpeech
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import pe.pucp.ranchaalerta.data.GfsRepository
import pe.pucp.ranchaalerta.model.Downscaler
import pe.pucp.ranchaalerta.model.Meta
import pe.pucp.ranchaalerta.model.RanchaRules
import pe.pucp.ranchaalerta.model.Resultado
import java.util.Locale

sealed interface Estado {
    data object Inicio : Estado
    data class Cargando(val descargando: Boolean) : Estado
    data object Listo : Estado
    data class Error(val detalle: String) : Estado
}

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("rancha", Context.MODE_PRIVATE)
    val meta = Meta(app)

    var idioma by mutableStateOf(if (prefs.getString("idioma", "es") == "qu") Idioma.QU else Idioma.ES)
        private set
    var tutorialVisto by mutableStateOf(prefs.getBoolean("tutorial", false))
        private set
    var estado by mutableStateOf<Estado>(Estado.Inicio)
        private set
    var resultado by mutableStateOf<Resultado?>(null)
        private set
    var analisis by mutableStateOf<RanchaRules.Analisis?>(null)
        private set
    var demo by mutableStateOf<String?>(null)
        private set
    var lat by mutableStateOf(prefs.getFloat("lat", Float.NaN).toDouble().takeIf { !it.isNaN() })
        private set
    var lon by mutableStateOf(prefs.getFloat("lon", Float.NaN).toDouble().takeIf { !it.isNaN() })
        private set
    var aviso by mutableStateOf<String?>(null)
    var capa by mutableStateOf(0)
    var global by mutableStateOf(false)
    var hora by mutableStateOf(0)
    val progreso = MutableStateFlow(0f)

    private var ds: Downscaler? = null
    private var cargadoEn = 0L
    private var trabajo: Job? = null
    private var lluvia: DoubleArray? = null
    private var tts: TextToSpeech? = null
    private var ttsListo = false

    init {
        tts = TextToSpeech(app) { st ->
            if (st == TextToSpeech.SUCCESS) {
                val r = tts?.setLanguage(Locale("es", "PE"))
                if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) tts?.setLanguage(Locale("es"))
                ttsListo = true
            }
        }
        if (tutorialVisto) cargar(null)
    }

    fun cambiarIdioma(i: Idioma) {
        idioma = i; prefs.edit().putString("idioma", if (i == Idioma.QU) "qu" else "es").apply()
    }

    fun terminarTutorial() {
        val primera = !tutorialVisto
        tutorialVisto = true; prefs.edit().putBoolean("tutorial", true).apply()
        if (primera || resultado == null) cargar(null)
    }

    fun verTutorial() { tutorialVisto = false }

    /** Descarga el GFS (o abre un demo) y corre el modelo en el celular. */
    fun cargar(demoFecha: String?) {
        if (estado is Estado.Cargando) return
        if (demoFecha == null && demo == null && resultado != null && System.currentTimeMillis() - cargadoEn < 3 * 3600_000L) return
        trabajo?.cancel()
        trabajo = viewModelScope.launch {
            try {
                estado = Estado.Cargando(descargando = demoFecha == null)
                progreso.value = 0f
                val ctx = getApplication<Application>()
                val serie = withContext(Dispatchers.IO) {
                    if (demoFecha != null) GfsRepository.demo(ctx, demoFecha) else GfsRepository.descargar()
                }
                if (serie.n < GfsRepository.PASADO + 24) throw RuntimeException("Pronóstico incompleto")
                estado = Estado.Cargando(descargando = false)
                val r = withContext(Dispatchers.Default) {
                    val d = ds ?: Downscaler(ctx).also { ds = it }
                    d.correr(serie) { p -> progreso.value = p }
                }
                resultado = r; demo = demoFecha; cargadoEn = System.currentTimeMillis()
                hora = 0; lluvia = null
                estado = Estado.Listo
                actualizarChacra()
            } catch (e: OutOfMemoryError) {
                estado = Estado.Error("memoria")
            } catch (e: Exception) {
                estado = Estado.Error(e.message ?: e.javaClass.simpleName)
            }
        }
    }

    /** Elige la chakra. Devuelve false si está fuera de la zona del modelo. */
    fun elegir(la: Double, lo: Double): Boolean {
        if (meta.celda(la, lo) == null) return false
        lat = la; lon = lo
        prefs.edit().putFloat("lat", la.toFloat()).putFloat("lon", lo.toFloat()).apply()
        lluvia = null
        actualizarChacra()
        return true
    }

    private fun actualizarChacra() {
        val r = resultado ?: return
        val la = lat ?: return
        val lo = lon ?: return
        viewModelScope.launch {
            val ll = if (demo == null) GfsRepository.lluvia(la, lo, r.times) else null
            lluvia = ll
            analisis = withContext(Dispatchers.Default) { RanchaRules.analizar(meta, r, la, lo, ll) }
        }
    }

    fun hablar(texto: String) {
        if (ttsListo) tts?.speak(texto, TextToSpeech.QUEUE_FLUSH, null, "rancha")
    }

    override fun onCleared() {
        tts?.shutdown()
        super.onCleared()
    }
}
