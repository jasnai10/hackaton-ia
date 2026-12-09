package pe.pucp.ranchaalerta.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.location.LocationManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import pe.pucp.ranchaalerta.data.GfsRepository
import pe.pucp.ranchaalerta.model.Meta
import pe.pucp.ranchaalerta.model.RanchaRules
import pe.pucp.ranchaalerta.model.Resultado
import kotlin.math.hypot
import kotlin.math.roundToInt

// ---------------- Colores y tema ----------------
private val Verde = Color(0xFF0F6E56)
private val Fondo = Color(0xFFF6F8F7)
private val NivelTxt = listOf(Color(0xFF27500A), Color(0xFF854F0B), Color(0xFFA32D2D))
private val NivelBg = listOf(Color(0xFFEAF3DE), Color(0xFFFAEEDA), Color(0xFFFCEBEB))
private val NivelPunto = listOf(Color(0xFF639922), Color(0xFFEF9F27), Color(0xFFE24B4A))

private val Esquema = lightColorScheme(primary = Verde, onPrimary = Color.White, secondary = Color(0xFF1D9E75),
    background = Fondo, surface = Color.White)

@Composable
fun RanchaApp(vm: AppViewModel) {
    MaterialTheme(colorScheme = Esquema) {
        Surface(Modifier.fillMaxSize(), color = Fondo) {
            val tx = Tx(vm.idioma)
            if (!vm.tutorialVisto) Tutorial(vm, tx) else Inicio(vm, tx)
        }
    }
}

// ---------------- Selector de idioma (siempre visible) ----------------
@Composable
private fun SelectorIdioma(vm: AppViewModel, tx: Tx) {
    Row(Modifier.background(Color(0xFFE6ECE9), RoundedCornerShape(50)).padding(3.dp)) {
        listOf(Idioma.ES to tx.espanol, Idioma.QU to tx.quechua).forEach { (i, nombre) ->
            val sel = vm.idioma == i
            Text(nombre, Modifier
                .background(if (sel) Verde else Color.Transparent, RoundedCornerShape(50))
                .pointerInput(i) { detectTapGestures { vm.cambiarIdioma(i) } }
                .padding(horizontal = 12.dp, vertical = 8.dp),
                color = if (sel) Color.White else Color(0xFF33403A), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

// ---------------- Tutorial (primera vez) ----------------
@Composable
private fun Tutorial(vm: AppViewModel, tx: Tx) {
    var paso by remember { mutableIntStateOf(0) }
    val pasos = listOf(
        Triple(Icons.Filled.Place, tx.tut1Tit, tx.tut1),
        Triple(Icons.Filled.Warning, tx.tut2Tit, tx.tut2),
        Triple(Icons.Filled.CheckCircle, tx.tut3Tit, tx.tut3),
        Triple(Icons.Filled.PlayArrow, tx.tut4Tit, tx.tut4),
    )
    val (icono, titulo, texto) = pasos[paso]
    Box(Modifier.fillMaxSize()) {
        FondoPaisaje(Modifier.fillMaxSize())
        // Velo claro para que el texto se lea bien sobre el paisaje
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
            0f to Color.White.copy(alpha = 0.55f), 0.45f to Color.White.copy(alpha = 0.9f), 1f to Color.White.copy(alpha = 0.6f))))
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                SelectorIdioma(vm, tx)
                TextButton(onClick = { vm.terminarTutorial() }) { Text(tx.tutSaltar, fontSize = 17.sp) }
            }
            Spacer(Modifier.weight(1f))
            Box(Modifier.size(132.dp).background(NivelBg[if (paso == 1) 1 else 0], CircleShape), contentAlignment = Alignment.Center) {
                Icon(icono, contentDescription = null, tint = if (paso == 1) NivelTxt[1] else Verde, modifier = Modifier.size(76.dp))
            }
            Spacer(Modifier.height(24.dp))
            Text(titulo, fontSize = 30.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, color = Color(0xFF1F2421))
            Spacer(Modifier.height(12.dp))
            Text(texto, fontSize = 21.sp, textAlign = TextAlign.Center, lineHeight = 29.sp, color = Color(0xFF3C4541))
            if (paso == 1) {
                Spacer(Modifier.height(18.dp))
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    tx.tut2Colores.forEachIndexed { n, (color, significado) ->
                        Row(Modifier.fillMaxWidth().background(NivelBg[n], RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(30.dp).background(NivelPunto[n], CircleShape))
                            Spacer(Modifier.width(14.dp))
                            Text(color, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = NivelTxt[n], modifier = Modifier.width(104.dp))
                            Text(significado, fontSize = 19.sp, color = Color(0xFF1F2421), modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(bottom = 16.dp)) {
                pasos.indices.forEach { Box(Modifier.size(if (it == paso) 14.dp else 10.dp).background(if (it == paso) Verde else Color(0xFFC9CFCB), CircleShape)) }
            }
            Button(onClick = { if (paso < pasos.size - 1) paso++ else vm.terminarTutorial() },
                modifier = Modifier.fillMaxWidth().height(64.dp), shape = RoundedCornerShape(16.dp)) {
                Text(if (paso < pasos.size - 1) tx.tutSiguiente else tx.tutEmpezar, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

// ---------------- Fondo: paisaje andino ----------------
/**
 * Si existe res/drawable/fondo.jpg (o .png / .webp) se usa esa foto;
 * si no, se dibuja un paisaje de cordillera nevada con chakras.
 */
@SuppressLint("DiscouragedApi")
@Composable
private fun FondoPaisaje(mod: Modifier) {
    val ctx = LocalContext.current
    val foto = remember { ctx.resources.getIdentifier("fondo", "drawable", ctx.packageName) }
    if (foto != 0) {
        Image(painterResource(foto), contentDescription = null, contentScale = ContentScale.Crop, modifier = mod)
        return
    }
    Canvas(mod) {
        val w = size.width; val h = size.height
        // Cielo
        drawRect(Brush.verticalGradient(listOf(Color(0xFF8EC5E8), Color(0xFFDCEFF8)), endY = h * 0.5f))
        // Cordillera (montañas lejanas) con nieve
        val picos = listOf(0f to 0.30f, 0.18f to 0.17f, 0.34f to 0.27f, 0.52f to 0.12f, 0.70f to 0.24f, 0.86f to 0.15f, 1f to 0.26f)
        val base = h * 0.46f
        val cerro = Path().apply {
            moveTo(0f, base)
            picos.forEachIndexed { i, (x, y) ->
                lineTo(x * w, y * h)
                if (i < picos.size - 1) { val (x2, _) = picos[i + 1]; lineTo((x + x2) / 2 * w, (y + 0.10f) * h) }
            }
            lineTo(w, base); close()
        }
        drawPath(cerro, Brush.verticalGradient(listOf(Color(0xFF7D8B99), Color(0xFF9FAAB0)), startY = h * 0.12f, endY = base))
        picos.forEach { (x, y) ->
            val nieve = Path().apply {
                moveTo(x * w, y * h); lineTo(x * w - w * 0.055f, y * h + h * 0.045f)
                lineTo(x * w - w * 0.015f, y * h + h * 0.035f); lineTo(x * w + w * 0.02f, y * h + h * 0.05f)
                lineTo(x * w + w * 0.06f, y * h + h * 0.04f); close()
            }
            drawPath(nieve, Color.White)
        }
        // Lomas verdes
        fun loma(y0: Float, amp: Float, color: Color) {
            val p = Path().apply {
                moveTo(0f, y0 * h)
                cubicTo(w * 0.25f, (y0 - amp) * h, w * 0.55f, (y0 + amp) * h, w, (y0 - amp * 0.6f) * h)
                lineTo(w, h); lineTo(0f, h); close()
            }
            drawPath(p, color)
        }
        loma(0.47f, 0.05f, Color(0xFF7FA867))
        loma(0.56f, 0.06f, Color(0xFF5E9150))
        loma(0.68f, 0.05f, Color(0xFF477D3E))
        // Surcos de papa
        for (i in 0 until 9) {
            val y = h * (0.74f + i * 0.03f)
            drawLine(Color(0xFF3A6B33), Offset(0f, y), Offset(w, y - h * 0.02f), strokeWidth = h * 0.006f)
        }
    }
}

// ---------------- Pantalla principal ----------------
@Composable
private fun Inicio(vm: AppViewModel, tx: Tx) {
    val ctx = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    var verMas by remember { mutableStateOf(false) }
    val permiso = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) usarUbicacion(ctx, vm, tx)
    }

    Box(Modifier.fillMaxSize()) {
    FondoPaisaje(Modifier.fillMaxSize())
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState())
        .padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Barra superior
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp)
            .background(Color.White.copy(alpha = 0.92f), RoundedCornerShape(18.dp))
            .padding(start = 16.dp, top = 10.dp, bottom = 10.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(tx.titulo, fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Verde)
                Text(tx.subtitulo, fontSize = 14.sp, color = Color(0xFF5F6662))
            }
            SelectorIdioma(vm, tx)
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Filled.Menu, contentDescription = "Menú", modifier = Modifier.size(30.dp)) }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text(tx.verTutorial, fontSize = 17.sp) }, onClick = { menu = false; vm.verTutorial() })
                    GfsRepository.DEMOS.forEach { f ->
                        DropdownMenuItem(text = { Text("${tx.ejemplo} ${fechaCorta(f)}", fontSize = 17.sp) }, onClick = { menu = false; vm.cargar(f) })
                    }
                    if (vm.demo != null) DropdownMenuItem(text = { Text(tx.volverHoy, fontSize = 17.sp) }, onClick = { menu = false; vm.cargar(null) })
                }
            }
        }

        if (vm.demo != null) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp).background(Color(0xFFEEEDFE), RoundedCornerShape(14.dp))
                .padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${tx.ejemplo} ${fechaCorta(vm.demo!!)}", Modifier.weight(1f), fontSize = 15.sp, color = Color(0xFF3C3489))
                TextButton(onClick = { vm.cargar(null) }) { Text(tx.volverHoy, fontSize = 15.sp) }
            }
        }

        when (val e = vm.estado) {
            is Estado.Cargando -> Cargando(vm, tx, e.descargando)
            is Estado.Error -> ErrorRed(vm, tx)
            else -> {}
        }

        val r = vm.resultado
        if (r != null) {
            MapaConPueblos(vm, tx, r, onGps = {
                if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED) usarUbicacion(ctx, vm, tx)
                else permiso.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
            })
            val a = vm.analisis
            if (vm.lat != null && a != null) {
                Resumen(vm, tx, a)
                OutlinedButton(onClick = { verMas = !verMas }, shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.outlinedButtonColors(containerColor = Color.White),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).heightIn(min = 52.dp)) {
                    Icon(Icons.Filled.Info, contentDescription = null); Spacer(Modifier.width(8.dp))
                    Text(if (verMas) tx.verMenos else tx.verMas, fontSize = 18.sp)
                }
                if (verMas) Detalles(vm, tx, a)
            }
        }
        Spacer(Modifier.height(12.dp))
    }
    }
}

@Composable
private fun Tarjeta(bg: Color = Color.White, contenido: @Composable () -> Unit) {
    Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp), shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = bg), elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)) {
        Column(Modifier.padding(18.dp)) { contenido() }
    }
}

@Composable
private fun Cargando(vm: AppViewModel, tx: Tx, descargando: Boolean) {
    val p by vm.progreso.collectAsState()
    Tarjeta {
        Text(if (descargando) tx.descargando else tx.calculando, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(12.dp))
        if (descargando) LinearProgressIndicator(Modifier.fillMaxWidth().height(10.dp))
        else LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth().height(10.dp))
        Spacer(Modifier.height(10.dp))
        if (!descargando) Text("${(p * 100).roundToInt()} %", fontSize = 18.sp)
        Text(tx.calculandoNota, fontSize = 15.sp, color = Color(0xFF5F6662))
    }
}

@Composable
private fun ErrorRed(vm: AppViewModel, tx: Tx) {
    Tarjeta(NivelBg[2]) {
        Text(tx.errorRed, fontSize = 19.sp, color = NivelTxt[2])
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(onClick = { vm.cargar(GfsRepository.DEMOS.first()) }, modifier = Modifier.height(56.dp)) { Text(tx.verEjemplo, fontSize = 18.sp) }
            OutlinedButton(onClick = { vm.cargar(null) }, modifier = Modifier.height(56.dp)) { Text(tx.reintentar, fontSize = 18.sp) }
        }
    }
}

// ---------------- Mapa de 3 km (dibujado en el celular, sin internet) ----------------
private val Escalas = listOf(
    listOf(0xFFFFFFCC, 0xFFFED976, 0xFFFD8D3C, 0xFFE31A1C, 0xFF800026),   // rancha (horas húmedas)
    listOf(0xFF313695, 0xFF74ADD1, 0xFFFFFFBF, 0xFFF46D43, 0xFFA50026),   // temperatura
    listOf(0xFFFFFFD9, 0xFFC7E9B4, 0xFF41B6C4, 0xFF225EA8, 0xFF081D58),   // humedad
    listOf(0xFF440154, 0xFF3B528B, 0xFF21918C, 0xFF5EC962, 0xFFFDE725),   // viento
).map { l -> l.map { Color(it) } }

private fun colorEn(esc: List<Color>, f: Float): Color {
    val x = f.coerceIn(0f, 1f) * (esc.size - 1); val i = x.toInt().coerceAtMost(esc.size - 2); val t = x - i
    val a = esc[i]; val b = esc[i + 1]
    return Color(a.red + (b.red - a.red) * t, a.green + (b.green - a.green) * t, a.blue + (b.blue - a.blue) * t, 0.9f)
}

/** Valores de la capa por celda (fila 0 = sur). */
private fun campo(meta: Meta, r: Resultado, capa: Int, global: Boolean, h: Int): FloatArray {
    val P = meta.ny * meta.nx; val G4 = 17 * 13 * 4
    fun v(hh: Int, p: Int, k: Int): Float =
        if (global) r.xs[hh * G4 + meta.gfsDeCelda[p] * 4 + k] else r.y[(hh * P + p) * 4 + k]
    return FloatArray(P) { p ->
        when (capa) {
            0 -> { var c = 0; for (hh in h until minOf(r.n, h + 24)) if (v(hh, p, 0) >= 90f) c++; c.toFloat() }
            1 -> v(h, p, 1) - 273.15f
            2 -> v(h, p, 0)
            else -> (hypot(v(h, p, 2).toDouble(), v(h, p, 3).toDouble()) * 3.6).toFloat()
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MapaConPueblos(vm: AppViewModel, tx: Tx, r: Resultado, onGps: () -> Unit) {
    val meta = vm.meta
    val ctx = LocalContext.current
    val h = vm.hora.coerceIn(0, r.n - 1)
    val (img, rango) = remember(r, vm.capa, vm.global, h) {
        val z = campo(meta, r, vm.capa, vm.global, h)
        val zModelo = if (vm.global) campo(meta, r, vm.capa, false, h) else z
        val lo = if (vm.capa == 0) 0f else zModelo.min(); val hi = if (vm.capa == 0) 24f else zModelo.max()
        val bmp = Bitmap.createBitmap(meta.nx, meta.ny, Bitmap.Config.ARGB_8888)
        for (i in 0 until meta.ny) for (k in 0 until meta.nx) {
            val f = (z[i * meta.nx + k] - lo) / (hi - lo).coerceAtLeast(1e-3f)
            bmp.setPixel(k, meta.ny - 1 - i, colorEn(Escalas[vm.capa], f).toArgb())
        }
        bmp.asImageBitmap() to (lo to hi)
    }

    val capas = listOf(tx.capaRancha, tx.capaTemp, tx.capaHumedad, tx.capaViento)
    Tarjeta {
        // Qué ver: 2 x 2 botones del mismo tamaño, más el detalle 3 km / 27 km
        Text(tx.verCapa, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF33403A))
        Spacer(Modifier.height(10.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            capas.chunked(2).forEachIndexed { fila, par ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    par.forEachIndexed { j, n -> val i = fila * 2 + j; Chip(n, vm.capa == i, Modifier.weight(1f)) { vm.capa = i } }
                }
            }
            Row(Modifier.fillMaxWidth().background(Color(0xFFE6ECE9), RoundedCornerShape(12.dp)).padding(3.dp)) {
                Segmento(tx.modelo3km, !vm.global, Modifier.weight(1f)) { vm.global = false }
                Segmento(tx.gfs27km, vm.global, Modifier.weight(1f)) { vm.global = true }
            }
        }

        // Mapa completo de la zona
        Spacer(Modifier.height(14.dp))
        Text(tx.tocaMapa, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF33403A))
        Spacer(Modifier.height(8.dp))
        MapaCanvas(meta, img, vm, Modifier.fillMaxWidth()) { la, lo ->
            if (!vm.elegir(la, lo)) Toast.makeText(ctx, tx.fueraZona, Toast.LENGTH_SHORT).show()
        }

        // Leyenda
        Spacer(Modifier.height(10.dp))
        Text(if (vm.capa == 0) tx.leyRancha else capas[vm.capa], fontSize = 14.sp, color = Color(0xFF5F6662))
        Spacer(Modifier.height(4.dp))
        Box(Modifier.fillMaxWidth().height(12.dp).background(Brush.horizontalGradient(Escalas[vm.capa]), RoundedCornerShape(6.dp)))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(fmtNum(rango.first), fontSize = 13.sp); Text(fmtNum(rango.second), fontSize = 13.sp)
        }

        // Hora
        val lima = RanchaRules.aLima(r.times[h])
        Text("${tx.dias[lima.dayOfWeek.value - 1]} ${"%02d".format(lima.dayOfMonth)} · ${"%02d".format(lima.hour)}:00",
            fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp))
        Slider(value = h.toFloat(), onValueChange = { vm.hora = it.roundToInt() }, valueRange = 0f..(r.n - 1).toFloat().coerceAtLeast(1f),
            colors = SliderDefaults.colors(thumbColor = Verde, activeTrackColor = Verde))
    }

    // Selección de pueblo
    Tarjeta {
        Text(tx.tuPueblo, fontSize = 19.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(10.dp))
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            meta.lugares.forEach { l ->
                val sel = vm.lat == l.lat && vm.lon == l.lon
                Box(Modifier.heightIn(min = 48.dp)
                    .background(if (sel) Verde else Color.White, RoundedCornerShape(24.dp))
                    .border(1.dp, if (sel) Verde else Color(0xFFC9CFCB), RoundedCornerShape(24.dp))
                    .pointerInput(l) { detectTapGestures { vm.elegir(l.lat, l.lon) } }
                    .padding(horizontal = 18.dp, vertical = 10.dp), contentAlignment = Alignment.Center) {
                    Text(l.nombre.substringBefore(" ("), fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
                        color = if (sel) Color.White else Color(0xFF1F2421), maxLines = 1)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Button(onClick = onGps, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp), shape = RoundedCornerShape(14.dp)) {
            Icon(Icons.Filled.LocationOn, contentDescription = null); Spacer(Modifier.width(8.dp))
            Text(tx.miUbicacion, fontSize = 18.sp, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun Segmento(texto: String, sel: Boolean, mod: Modifier, onClick: () -> Unit) {
    Box(mod.heightIn(min = 44.dp)
        .background(if (sel) Color.White else Color.Transparent, RoundedCornerShape(10.dp))
        .pointerInput(texto, sel) { detectTapGestures { onClick() } }
        .padding(horizontal = 6.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
        Text(texto, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
            color = if (sel) Verde else Color(0xFF5F6662), textAlign = TextAlign.Center)
    }
}

private fun fmtNum(x: Float) = if (kotlin.math.abs(x) >= 10) x.roundToInt().toString() else "%.1f".format(x)

@Composable
private fun Chip(texto: String, sel: Boolean, mod: Modifier, onClick: () -> Unit) {
    Box(mod.heightIn(min = 48.dp)
        .background(if (sel) Verde else Color.White, RoundedCornerShape(12.dp))
        .border(1.dp, if (sel) Verde else Color(0xFFDFE3E0), RoundedCornerShape(12.dp))
        .pointerInput(texto, sel) { detectTapGestures { onClick() } }
        .padding(horizontal = 8.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
        Text(texto, fontSize = 16.sp, color = if (sel) Color.White else Color(0xFF1F2421), textAlign = TextAlign.Center,
            fontWeight = FontWeight.SemiBold, maxLines = 2)
    }
}

@Composable
private fun MapaCanvas(meta: Meta, img: ImageBitmap, vm: AppViewModel, mod: Modifier, onTap: (Double, Double) -> Unit) {
    val celda = vm.lat?.let { la -> vm.lon?.let { lo -> meta.celda(la, lo) } }
    val pueblos = remember(meta) { meta.lugares.mapNotNull { l -> meta.celda(l.lat, l.lon)?.let { Triple(l, l.nombre.substringBefore(" ("), it) } } }
    // Toda la zona del modelo: la relación ancho/alto es 1:2. Se usa todo el ancho (con un tope de alto).
    BoxWithConstraints(mod, contentAlignment = Alignment.Center) {
        val alto = minOf(maxWidth * 2, 620.dp)
        Canvas(Modifier.size(alto / 2, alto).border(1.dp, Verde, RoundedCornerShape(6.dp))
            .pointerInput(meta) {
                detectTapGestures { o ->
                    val kf = o.x / size.width * meta.nx; val yf = o.y / size.height * meta.ny
                    // Si toca cerca de un pueblo, se elige ese pueblo
                    val cerca = pueblos.minByOrNull { (_, _, c) -> hypot((c.second + 0.5f - kf).toDouble(), (meta.ny - c.first - 0.5f - yf).toDouble()) }
                    if (cerca != null && hypot((cerca.third.second + 0.5f - kf).toDouble(), (meta.ny - cerca.third.first - 0.5f - yf).toDouble()) < 2.0) {
                        onTap(cerca.first.lat, cerca.first.lon); return@detectTapGestures
                    }
                    val k = kf.toInt().coerceIn(0, meta.nx - 1)
                    val i = meta.ny - 1 - yf.toInt().coerceIn(0, meta.ny - 1)
                    onTap(meta.lats[i], meta.lons[k])
                }
            }) {
            drawImage(img, dstOffset = IntOffset.Zero, dstSize = IntSize(size.width.toInt(), size.height.toInt()), filterQuality = FilterQuality.None)
            val cw = size.width / meta.nx; val ch = size.height / meta.ny
            fun centro(c: Pair<Int, Int>) = Offset((c.second + 0.5f) * cw, (meta.ny - 1 - c.first + 0.5f) * ch)
            val ts = 13.sp.toPx()
            val borde = android.graphics.Paint().apply {
                textSize = ts; isAntiAlias = true; isFakeBoldText = true; color = android.graphics.Color.WHITE
                style = android.graphics.Paint.Style.STROKE; strokeWidth = 4.dp.toPx()
            }
            val letra = android.graphics.Paint().apply { textSize = ts; isAntiAlias = true; isFakeBoldText = true; color = android.graphics.Color.BLACK }
            pueblos.forEach { (l, n, c) ->
                val o = centro(c)
                val sel = vm.lat == l.lat && vm.lon == l.lon
                drawCircle(Color.White, 5.dp.toPx(), o); drawCircle(if (sel) Verde else Color(0xFF26215C), 3.5.dp.toPx(), o)
                // Nombre a la izquierda si queda muy pegado al borde derecho
                val ancho = letra.measureText(n)
                val x = if (o.x + 8.dp.toPx() + ancho > size.width) o.x - 8.dp.toPx() - ancho else o.x + 8.dp.toPx()
                val y = o.y + ts / 3
                drawContext.canvas.nativeCanvas.drawText(n, x, y, borde)
                drawContext.canvas.nativeCanvas.drawText(n, x, y, letra)
            }
            celda?.let {
                val o = centro(it)
                drawCircle(Color.White, 11.dp.toPx(), o); drawCircle(Color(0xFF26215C), 8.dp.toPx(), o)
                drawCircle(Color.White, 14.dp.toPx(), o, style = Stroke(2.dp.toPx()))
            }
        }
    }
}

// ---------------- Resumen para el agricultor ----------------
private fun fechaCorta(f: String) = f.split("-").let { "${it[2]}/${it[1]}/${it[0]}" }

private fun textoVentana(tx: Tx, v: RanchaRules.Ventana) =
    "${tx.dias[v.inicio.dayOfWeek.value - 1]} ${"%02d".format(v.inicio.dayOfMonth)}, ${"%02d".format(v.inicio.hour)}:00 – ${"%02d".format(v.fin.hour)}:00"

private fun mensajes(tx: Tx, a: RanchaRules.Analisis): Pair<String, String> {
    val pr = a.primerRiesgo
    return if (pr != null) {
        val cab = tx.cabeceraRiesgo("${tx.dias[pr.dayOfWeek.value - 1]} ${"%02d".format(pr.dayOfMonth)}")
        val v = a.ventanaAntes
        cab to (if (v != null) tx.mejorHora(textoVentana(tx, v)) + (if (v.confiable) "" else " " + tx.vientoLimite) else tx.sinVentana)
    } else {
        tx.cabeceraBajo to (tx.sinNecesidad + (a.ventanas.firstOrNull()?.let { " " + tx.mejorHora(textoVentana(tx, it)) } ?: ""))
    }
}

@Composable
private fun Resumen(vm: AppViewModel, tx: Tx, a: RanchaRules.Analisis) {
    val n = a.nivel
    val (cab, msg) = mensajes(tx, a)
    val nivelTxt = listOf(tx.nivelBajo, tx.nivelMedio, tx.nivelAlto)[n]
    Tarjeta(NivelBg[n]) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(56.dp).background(NivelPunto[n], CircleShape), contentAlignment = Alignment.Center) {
                Icon(if (n == 0) Icons.Filled.CheckCircle else Icons.Filled.Warning, contentDescription = null, tint = Color.White, modifier = Modifier.size(34.dp))
            }
            Spacer(Modifier.width(12.dp))
            Text(nivelTxt, fontSize = 30.sp, fontWeight = FontWeight.Bold, color = NivelTxt[n])
        }
        Spacer(Modifier.height(10.dp))
        Text(cab, fontSize = 21.sp, fontWeight = FontWeight.SemiBold, color = NivelTxt[n], lineHeight = 28.sp)
        Spacer(Modifier.height(8.dp))
        Text(msg, fontSize = 20.sp, color = Color(0xFF1F2421), lineHeight = 27.sp)
        Spacer(Modifier.height(12.dp))
        Button(onClick = { vm.hablar("$nivelTxt. $cab. $msg") }, modifier = Modifier.height(56.dp), shape = RoundedCornerShape(14.dp)) {
            Icon(Icons.Filled.PlayArrow, contentDescription = null); Spacer(Modifier.width(6.dp))
            Text(tx.escuchar, fontSize = 19.sp)
        }
    }

    Tarjeta {
        Text(tx.tresDias, fontSize = 19.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(10.dp))
        if (a.dias.isEmpty()) Text(tx.ningunDia, fontSize = 16.sp)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            a.dias.take(3).forEach { d ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.size(64.dp).background(NivelPunto[d.nivel], CircleShape), contentAlignment = Alignment.Center) {
                        Text("%02d".format(d.fecha.dayOfMonth), fontSize = 22.sp, color = Color.White, fontWeight = FontWeight.Bold)
                    }
                    Text(tx.dias[d.fecha.dayOfWeek.value - 1], fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                    Text(listOf(tx.nivelBajo, tx.nivelMedio, tx.nivelAlto)[d.nivel], fontSize = 14.sp, color = NivelTxt[d.nivel])
                    Text("${d.horasRh90} ${tx.horasHumedas}", fontSize = 14.sp, color = Color(0xFF5F6662))
                }
            }
        }
    }

    Tarjeta {
        Text(tx.ventanasTit, fontSize = 19.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        if (a.ventanas.isEmpty()) Text(tx.ningunaVentana, fontSize = 17.sp)
        a.ventanas.take(5).forEach { v ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
                Icon(if (v.confiable) Icons.Filled.CheckCircle else Icons.Filled.Warning, contentDescription = null,
                    tint = if (v.confiable) NivelPunto[0] else NivelPunto[1])
                Spacer(Modifier.width(8.dp))
                Text(textoVentana(tx, v), fontSize = 18.sp)
            }
        }
        if (!a.lluviaDisponible) Text(tx.sinLluvia, fontSize = 14.sp, color = Color(0xFF5F6662))
        Spacer(Modifier.height(8.dp))
        Text(tx.antesDeAplicar, fontSize = 15.sp, color = Color(0xFF5F6662), lineHeight = 21.sp)
    }
}

@Composable
private fun Detalles(vm: AppViewModel, tx: Tx, a: RanchaRules.Analisis) {
    val h24 = a.horas.take(24)
    Tarjeta {
        Text(tx.confianza, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Text(tx.confNivel(a.confianza), fontSize = 17.sp)
        Text(tx.errorTipico("%.1f".format(h24.map { it.errT }.average()), h24.map { it.errRh }.average().roundToInt().toString(),
            "%.1f".format(h24.map { it.errV }.average())), fontSize = 15.sp, color = Color(0xFF5F6662))
        if (a.oodFrac > 0.3) Text(tx.avisoOod, fontSize = 15.sp, color = NivelTxt[2], modifier = Modifier.padding(top = 6.dp))

        HorizontalDivider(Modifier.padding(vertical = 12.dp))
        Text(tx.compTit, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Fila("", tx.modelo3km, tx.gfs27km, true)
        Fila(tx.compMin, "%.1f °C".format(h24.minOf { it.t }), "%.1f °C".format(h24.minOf { it.tGfs }))
        Fila(tx.compHum, "${h24.count { it.rh >= 90 }}", "${h24.count { it.rhGfs >= 90 }}")
        Fila(tx.compViento, "%.1f km/h".format(h24.map { it.viento }.average()), "%.1f km/h".format(h24.map { it.vientoGfs }.average()))
        Text(tx.compNota, fontSize = 14.sp, color = Color(0xFF5F6662), modifier = Modifier.padding(top = 4.dp))

        HorizontalDivider(Modifier.padding(vertical = 12.dp))
        Text(tx.horaPorHora, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Fila("", "°C · %", "km/h", true)
        a.horas.take(36).forEach { f ->
            Fila("${tx.dias[f.lima.dayOfWeek.value - 1]} ${"%02d".format(f.lima.hour)}h", "%.0f° · %d%%".format(f.t, f.rh.roundToInt()),
                "%.0f".format(f.viento) + (f.lluvia?.let { if (it >= 0.2) " · ${"%.1f".format(it)} mm" else "" } ?: ""))
        }

        HorizontalDivider(Modifier.padding(vertical = 12.dp))
        Text(tx.comoFunciona, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Text(tx.comoFuncionaTxt, fontSize = 15.sp, lineHeight = 21.sp)
        Text("${tx.modelo} ${vm.meta.version} · ${vm.meta.redes} · ${a.altitud} m", fontSize = 13.sp, color = Color(0xFF8A918D), modifier = Modifier.padding(top = 6.dp))
    }
}

@Composable
private fun Fila(a: String, b: String, c: String, cabecera: Boolean = false) {
    val w = if (cabecera) FontWeight.Bold else FontWeight.Normal
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(a, Modifier.weight(1.3f), fontSize = 15.sp, fontWeight = w)
        Text(b, Modifier.weight(1f), fontSize = 15.sp, fontWeight = w, textAlign = TextAlign.End)
        Text(c, Modifier.weight(1f), fontSize = 15.sp, fontWeight = w, textAlign = TextAlign.End)
    }
}

// ---------------- Ubicación del teléfono ----------------
@SuppressLint("MissingPermission")
private fun usarUbicacion(ctx: Context, vm: AppViewModel, tx: Tx) {
    val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    val loc = listOf(LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER, LocationManager.PASSIVE_PROVIDER)
        .filter { runCatching { lm.isProviderEnabled(it) }.getOrDefault(false) }
        .mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }
        .maxByOrNull { it.time }
    if (loc == null) {
        Toast.makeText(ctx, tx.tocaMapa, Toast.LENGTH_LONG).show(); return
    }
    if (!vm.elegir(loc.latitude, loc.longitude)) Toast.makeText(ctx, tx.fueraZona, Toast.LENGTH_LONG).show()
}

@Suppress("unused")
private val IconoSinUso: ImageVector = Icons.Filled.Info
