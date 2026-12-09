# Refactorización: de web (FastAPI) a app nativa Android

Plan para llevar Rancha Alerta 3 km a una app Android nativa en Kotlin, con el modelo corriendo **en el celular**, sin servidor.

> **Aviso de plazo y de verificación.** La entrega vence hoy a las 23:59. El modelo exportado se verifica en Python (misma salida que PyTorch), pero el proyecto Android **no se puede compilar en el entorno donde se generó** (no hay acceso a los repositorios de Google y Maven). La primera compilación se hace en Android Studio. Para la entrega, la **app web probada** debe seguir siendo el producto principal, y la app Android se presenta como la versión móvil nativa.

---

## 1. Idea central: todo el modelo en un solo archivo ONNX

El riesgo más grande de pasar a Android es reescribir en Kotlin las features del entrenamiento (interpolación, lags, normalizaciones, relieve) y equivocarse en un detalle. Para evitarlo, **todo el cálculo numérico se empaqueta en un solo modelo ONNX**:

```
Entrada:  x     [N, 6, 17, 13, 4]   GFS en t−24, t−2, t−1, t, t+1, t+2  (como gfs_forecast.py)
          hora  [N]                 hora UTC (0–23)

Dentro:   interpolación 27 km → 3 km · relieve · armónicos de la hora · normalizaciones
          9 redes (U-Net, U-Net+expertos, DeepESD, LIIF) · promedio por familia · − λ·sesgo

Salida:   y       [N, 70, 35, 4]    RH, T, U, V a 3 km (igual que la app web)
          gfs     [N, 70, 35, 4]    GFS interpolado (para comparar)
          spread  [N, 70, 35, 3]    desacuerdo entre familias (RH, T, viento) → confianza
```

Kotlin solo descarga el GFS, arma `x` (6 horas por cada hora a predecir), llama a ONNX Runtime y aplica las reglas de rancha. Las reglas son sumas y comparaciones simples, fáciles de portar sin errores.

**Verificación:** `tools/exportar_onnx.py` compara la salida del ONNX con la de `app/modelo.py` (PyTorch) sobre el test oficial antes de copiarlo a la app.

**Tamaño:** la capa densa de DeepESD (35 M parámetros) se cuantiza a int8, y el resto queda en float32. El modelo queda en ~150 MB.

---

## 2. Qué pasa de Python a Kotlin

| Python (web) | Android | Cómo |
|---|---|---|
| `gfs_forecast.py` | `data/GfsRepository.kt` | Misma consulta a Open-Meteo (221 puntos en bloques de 50, `wind_speed_unit=ms`, `timezone=GMT`), misma conversión: T + 273.15, U = −v·sin(dir), V = −v·cos(dir) |
| `modelo.py` (features + redes) | `assets/rancha3km.onnx` + `model/Downscaler.kt` | El cálculo va dentro del ONNX; Kotlin arma los lags y llama a ONNX Runtime |
| `rancha.py` (reglas) | `model/RanchaRules.kt` | Mismos umbrales: Hutton adaptado, viento 3.2–9.6 km/h, T < 30 °C, RH > 50 %, sin lluvia 4 h, luz 6–17 h |
| `calibracion.json`, `static.npz` | `assets/meta.json` | Latitudes y longitudes, altitud de cada celda, tabla de confianza, detector "fuera de lo conocido" y comunidades |
| Modo demo (data 2024) | `assets/demo_*.bin` | Una ventana del GFS oficial ya armada, para usar la app sin internet |
| `server.py` + `web/` | `ui/` (Jetpack Compose) | Sin servidor: la pantalla llama directo al modelo |

---

## 3. Estructura del proyecto `android/`

```text
android/
├── settings.gradle.kts, build.gradle.kts, gradle.properties
├── app/
│   ├── build.gradle.kts              ← Compose, ONNX Runtime Android, corrutinas; los .onnx sin comprimir
│   └── src/main/
│       ├── AndroidManifest.xml       ← permisos: internet y ubicación aproximada
│       ├── assets/                   ← rancha3km.onnx, meta.json, demo_*.bin
│       ├── res/                      ← ícono y nombre de la app
│       └── java/pe/pucp/ranchaalerta/
│           ├── MainActivity.kt       ← arranque, idioma y navegación tutorial → inicio
│           ├── data/GfsRepository.kt ← descarga del GFS y de la lluvia (Open-Meteo)
│           ├── model/Meta.kt         ← lee meta.json
│           ├── model/Downscaler.kt   ← ONNX Runtime: ventanas → mapas de 3 km
│           ├── model/RanchaRules.kt  ← indicadores, ventanas, confianza
│           └── ui/
│               ├── AppViewModel.kt   ← estado: idioma, tutorial visto, última chacra, carga y cálculo
│               ├── Textos.kt         ← todos los textos en español y quechua (cambio instantáneo)
│               └── Pantallas.kt      ← Tutorial, Inicio (mapa + pueblos + resumen), detalles
```

---

## 4. Diseño UX/UI para personas poco familiarizadas con la tecnología

- **Tutorial la primera vez:** 4 pantallas grandes con un ícono y una frase: 1) elige tu chacra en el mapa, 2) mira el color (verde, amarillo, rojo), 3) mira la mejor hora para aplicar, 4) cambia de idioma cuando quieras. Se puede volver a ver desde el menú.
- **Mapa primero, pero simple:** el mapa de 3 km de la zona, sin fondo de calles (funciona sin internet). Las comunidades aparecen marcadas con su nombre, y se toca para elegir la chacra. Al lado, botones grandes con los pueblos y "Estoy en mi chakra" (ubicación del teléfono).
- **Una tarjeta grande** con un semáforo de color, un ícono y **una frase**: "Atención: el jueves viene mucha humedad".
- **Tres círculos de colores**, uno por día, y **"Mejor hora para aplicar"** en letra grande.
- **Botón "Escuchar"**: lee el mensaje en voz alta con la voz del teléfono. Solo en español, porque Android no trae voz en quechua.
- **Lo técnico, plegado:** confianza, modelo vs GFS y hora por hora quedan en "Ver más", para que no estorben.
- **Accesibilidad:** letra de 18–28 sp, botones de 56 dp o más, alto contraste, todo en español o quechua y sin tecnicismos en la pantalla principal.
- **Idioma:** selector Español / Runasimi en la barra y en el tutorial. Cambia toda la app al instante.

---

## 5. Quechua

Los textos en quechua (`ui/Textos.kt`) están escritos en un **quechua general**. **Debe revisarlos un hablante nativo de Áncash** antes de mostrarlos a agricultores: el quechua de Áncash (quechua I) difiere del sureño en vocabulario y morfología. Los nombres técnicos (rancha, GFS) se mantienen.

---

## 6. Cómo correrlo en Android Studio (celular por Wi-Fi)

1. Abrir la carpeta `android/` en Android Studio (Ladybug o más reciente) y esperar el *Gradle sync*.
2. En el celular (Android 11 o más reciente): *Opciones de desarrollador → Depuración inalámbrica*. Debe estar en la misma red Wi-Fi que la PC.
3. En Android Studio: *Device Manager → Pair Devices Using Wi-Fi* y escanear el QR (o usar el código de vinculación).
4. Elegir el celular y pulsar **Run ▶**. La primera instalación tarda porque el modelo pesa ~150 MB.

---

## 7. Rendimiento esperado

- **Primera vez:** calcular 72 horas × 9 redes en el celular toma **~1–3 minutos**, según el teléfono. Mientras tanto, la app muestra una barra de progreso.
- Después, el resultado se guarda y se reutiliza por 3 horas.
- **Memoria:** ~400–600 MB durante el cálculo. Se recomienda un celular con 4 GB de RAM o más.

---

## 8. Riesgos y cómo se mitigan

| Riesgo | Mitigación |
|---|---|
| Error al portar features a Kotlin | Las features van dentro del ONNX, verificado contra PyTorch |
| No compila a la primera (versiones de Gradle o Compose) | Versiones estables y compatibles entre sí; cualquier error de sync se corrige en Android Studio |
| Celular lento o con poca memoria | Cálculo por bloques de horas, con progreso; modo demo sin descarga |
| Sin internet en el campo | Modo demo y último pronóstico guardado |
| Quechua impreciso | Revisión de un hablante nativo antes de usarlo con agricultores |

---

## 9. Subir a GitHub

`android/app/src/main/assets/rancha3km.onnx` pesa ~151 MB y GitHub no acepta archivos de más de 100 MB. Dos opciones:

- **Git LFS:** `git lfs install && git lfs track "*.onnx"` antes de hacer commit.
- **No subirlo y regenerarlo:** `python tools/exportar_onnx.py` (con `data/` y `models/`) lo crea junto con `meta.json` y los demos.
