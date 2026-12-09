# Cómo abrir y correr Rancha Alerta

Dos formas de usar el producto:

- **A. App Android** (el modelo corre en el celular).
- **B. App web**, que es el respaldo probado: sirve si la Android no compila a tiempo.

---

## A. App Android (Android Studio + celular por Wi-Fi)

### 1. Lo que necesitas

| Qué | Detalle |
|---|---|
| PC | Windows, Mac o Linux con 8 GB de RAM o más y ~5 GB libres |
| Android Studio | Ladybug (2024.2) o más reciente: https://developer.android.com/studio |
| Celular | Android 11 o más reciente (para depurar por Wi-Fi), con 4 GB de RAM o más |
| Red | La PC y el celular en **la misma red Wi-Fi**. La primera vez, Android Studio descarga librerías (~1 GB) |

### 2. Abrir el proyecto

1. Descomprime el zip.
2. Abre Android Studio → **Open** → elige la carpeta **`repo/android`**. Elige esa carpeta, no `repo`.
3. Si pregunta *"Trust project?"*, pulsa **Trust Project**.
4. Espera el **Gradle sync**: la barra de abajo dice *"Gradle sync finished"*. La primera vez tarda 5–15 minutos.

Si al terminar el sync aparece un error, mira la sección 6.

### 3. Activar la depuración por Wi-Fi en el celular

1. **Ajustes → Acerca del teléfono** → toca **"Número de compilación"** 7 veces, hasta que diga *"Ya eres desarrollador"*.
2. **Ajustes → Sistema → Opciones de desarrollador** → activa **Depuración inalámbrica** y acepta en tu red Wi-Fi.

### 4. Vincular el celular con Android Studio

1. En Android Studio, abre la lista de dispositivos (arriba, junto al botón ▶) → **Pair Devices Using Wi-Fi**.
2. En el celular, dentro de **Depuración inalámbrica**, toca **"Vincular dispositivo con código QR"** y escanea el QR de la PC.
   - Si el QR no funciona, usa **"Vincular con código de sincronización"** y escribe el código en Android Studio.
3. Cuando quede vinculado, tu celular aparece en la lista de dispositivos.

Alternativa con cable USB: activa **Depuración USB**, conecta el cable y acepta el permiso en el celular.

### 5. Instalar y abrir

1. Elige tu celular en la lista y pulsa **Run ▶** (o `Shift + F10`).
2. La primera instalación tarda varios minutos, porque el modelo pesa ~150 MB.
3. La app se abre sola:
   - **Tutorial** (solo la primera vez): elige el idioma (Español / Runasimi) y avanza con **Siguiente**.
   - La app descarga el pronóstico y **calcula en el celular** (1–3 minutos la primera vez, con barra de progreso).
   - **Toca tu chakra** en el mapa, elige tu pueblo o pulsa **"Estoy en mi chakra"**.
4. **Sin internet:** menú ☰ → **"Ejemplo con datos de 05/03/2024"**. Funciona sin conexión y es ideal para el video.

### 6. Si algo falla

| Problema | Solución |
|---|---|
| *"Unsupported Java" / "requires Java 17"* | **Settings → Build Tools → Gradle → Gradle JDK** → elige **jbr-17** o **jbr-21** (el que trae Android Studio) y vuelve a sincronizar (🐘 *Sync Project*) |
| *"Failed to find target android-34"* o falta el SDK | **Tools → SDK Manager** → instala **Android 14 (API 34)** → *Sync* |
| Android Studio sugiere actualizar el **Android Gradle Plugin** | Acepta la actualización (*AGP Upgrade Assistant*) y vuelve a sincronizar |
| *"Could not resolve com.microsoft.onnxruntime…"* u otra librería | Revisa el internet de la PC y pulsa *Sync* otra vez. Si estás detrás de un proxy: **Settings → HTTP Proxy** |
| Error de **Kotlin / Compose compiler** | En `android/build.gradle.kts`, la versión de Kotlin (`2.0.20`) debe ser la misma en `kotlin.android` y en `kotlin.plugin.compose`. Si Android Studio propone otra versión, cambia las dos juntas |
| El celular no aparece | PC y celular en la misma Wi-Fi; desactiva y activa **Depuración inalámbrica**; o usa cable USB |
| *"INSTALL_FAILED_INSUFFICIENT_STORAGE"* | Libera ~500 MB en el celular |
| La app se cierra al calcular | Poca memoria: cierra otras apps o prueba en un celular de 4 GB o más |
| *"No hay internet"* en la app | Usa **"Ver ejemplo"** |
| Falta `rancha3km.onnx` (por ejemplo, si lo bajaste de GitHub sin LFS) | En la raíz del repo, con `data/` y `models/`: `pip install onnx onnxruntime` y luego `python tools/exportar_onnx.py` |

Si queda un error que no está en la tabla, copia el texto del panel **Build** (abajo) y envíalo.

### 7. Generar un APK para compartir (opcional)

**Build → Build App Bundle(s) / APK(s) → Build APK(s)** → *locate*. El archivo queda en `android/app/build/outputs/apk/debug/app-debug.apk` y se puede pasar al celular para instalarlo, permitiendo "orígenes desconocidos".

---

## B. App web (respaldo probado)

```bash
cd repo
python -m venv .venv
source .venv/bin/activate            # Windows: .venv\Scripts\activate
pip install -r requirements.txt
# Copia static.npz, train.npz y test.npz de la competencia de Kaggle en repo/data/
uvicorn app.server:app --host 0.0.0.0 --port 8000
```

- En la PC: `http://localhost:8000`
- En el celular, en la misma Wi-Fi: `http://<ip-de-tu-pc>:8000`
- Para el video (sin internet): `http://localhost:8000/?demo=2024-03-05&lat=-9.582&lon=-77.708`
