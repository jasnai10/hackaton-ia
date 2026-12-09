# Handoff · Rancha Alerta 3 km

Guía para que cualquier integrante del equipo corra la app, entienda el código y sepa qué se puede mejorar.

---

## 1. Qué es, en una línea

Web responsive (celular y PC) donde el productor de papa toca su chacra en un mapa de 3 km y ve, para los próximos 3 días, si vienen **condiciones favorables para la rancha** y las **ventanas para aplicar**, con la **confianza** del modelo. El mapa sale de nuestro modelo de Kaggle: GFS 17×13 (27 km) → 70×35 (3 km).

---

## 2. Cómo correrlo en local

### Requisitos

- Python 3.10 o más reciente (probado con 3.13).
- ~1 GB libre (PyTorch y los pesos). No necesita GPU: corre en CPU.
- Internet para el modo en vivo (Open-Meteo) y para el fondo del mapa (OpenStreetMap). **El modo demo funciona sin internet** y solo pierde el fondo del mapa.

### Pasos

```bash
# 1. Entorno
python -m venv .venv
source .venv/bin/activate            # Windows: .venv\Scripts\activate
pip install -r requirements.txt

# 2. Data oficial (no se sube a GitHub)
kaggle competitions download -c hackathon-ia-pucp-2026
unzip hackathon-ia-pucp-2026.zip -d data/
#    data/ debe tener: static.npz (obligatorio), train.npz y test.npz (para el modo demo)

# 3. Levantar la app (desde la raíz del repo)
uvicorn app.server:app --host 0.0.0.0 --port 8000
```

- En la PC: `http://localhost:8000`.
- En el celular, conectado a la misma red Wi-Fi: `http://<ip-de-tu-pc>:8000`. La IP sale con `ipconfig` en Windows o `ip addr` en Linux/Mac. Si no abre, revisa el firewall.
- **Atajo para el video**, que abre directo en modo demo con una chacra elegida:
  `http://localhost:8000/?demo=2024-03-05&lat=-9.582&lon=-77.708`

### Usar la app

1. Toca tu chacra en el mapa, elígela en la lista de arriba o usa el botón ◎ (tu ubicación).
2. Capas del mapa: **Rancha** (horas con humedad ≥ 90 % en las próximas 24 h), **Temperatura**, **Humedad** y **Viento**.
3. **Modelo 3 km / GFS 27 km / Diferencia:** compara lo que da el pronóstico global con nuestro modelo.
4. El deslizador cambia la hora del pronóstico.
5. Al pie del panel, la casilla **Demo con datos 2024** usa el GFS oficial del reto en lugar del de hoy.

### Versión de consola (sin interfaz)

```bash
python app/rancha.py --lat -9.28 --lon -77.65                        # pronóstico de hoy
python app/rancha.py --lat -9.28 --lon -77.65 --offline 2024-03-05   # demo
```

### Problemas comunes

| Síntoma | Causa | Solución |
|---|---|---|
| `FileNotFoundError: data/static.npz` | Falta la data de Kaggle | Paso 2 |
| Aviso "No se pudo obtener el pronóstico" | Sin internet o límite de Open-Meteo | Botón "Usar demo 2024", o esperar unos minutos |
| La primera consulta tarda ~20 s | Corren 9 redes sobre ~100 horas en CPU | Es normal; después queda en memoria (3 h en vivo) |
| El mapa no tiene fondo | Sin internet para las teselas de OpenStreetMap | Las capas del modelo igual se ven |
| No abre desde el celular | Firewall o servidor solo en `localhost` | Usar `--host 0.0.0.0` y permitir el puerto 8000 |
| Demo con fecha fuera de rango | Solo hay datos del 18-feb al 4-ago-2024 | Elegir una fecha dentro del rango |

---

## 3. Qué hace cada archivo

### Raíz

| Archivo | Qué es |
|---|---|
| `README.md` | Presentación del producto para el jurado: qué hace, cómo correrlo, video, integrantes |
| `REPORTE_PRODUCTO.md` | Las 6 preguntas que pide la plantilla |
| `PLATAFORMA.md` | Visión del producto, estructura y checklist de las bases |
| `HANDOFF.md` | Este documento |
| `requirements.txt` | Librerías: numpy, pandas, scipy, matplotlib, requests, torch, fastapi, uvicorn |
| `.gitignore` | Excluye `data/` y los `.npz` en general, salvo `models/*.npz`, que sí deben subirse |

### `app/` (el producto)

| Archivo | Qué hace |
|---|---|
| `server.py` | Servidor **FastAPI**. Carga el modelo una vez al iniciar y expone: `GET /` (la interfaz), `GET /api/meta` (límites del dominio, lugares y versión), `GET /api/pronostico?lat&lon[&demo]` (los indicadores de la chacra) y `GET /api/mapa?capa&fuente&k[&demo]` (la capa del mapa como PNG en base64, con su leyenda). Guarda cada corrida en memoria: la de hoy por 3 h y cada fecha demo sin vencimiento |
| `modelo.py` | **Motor de inferencia.** Clase `Downscaler`: lee `models/ensemble.json`, carga las redes (U-Net, RXNet, DeepESD, LIIF), arma **las mismas features** del entrenamiento (lags t−24, t−2…t+2, relieve, armónicos de la hora), predice, promedia por familia (U0 45 %, RX/LI/DE 18.3 % cada una) y resta la corrección de sesgo (λ = 0.25). Las arquitecturas son copia exacta de las del notebook |
| `rancha.py` | **Reglas de decisión.** `analizar()` toma la celda de la chacra y calcula: condiciones para la rancha por día (criterios Hutton adaptados a la altura), ventanas para aplicar (viento 3.2–9.6 km/h, T < 30 °C, RH > 50 %, luz del día y sin lluvia del GFS en 4 h), confianza calibrada y aviso de "fuera de lo conocido". `cargar()` obtiene el GFS (en vivo o demo) y `predecir()` corre el modelo y quita las 26 h de contexto. Los umbrales están arriba del archivo, con su fuente |
| `gfs_forecast.py` | **Oficial del reto, sin cambios.** Descarga el GFS de Open-Meteo en el formato del input X |
| `ejemplo_producto.py` | Ejemplo original del reto (alerta de heladas). Solo referencia |
| `web/index.html` | Estructura de la pantalla: mapa, barra superior, controles, leyenda y panel |
| `web/style.css` | Estilos. Bajo 900 px de ancho, panel inferior; desde 900 px, panel lateral |
| `web/app.js` | Lógica de la interfaz: estado (chacra, capa, fuente, hora, demo), llamadas a la API, dibujo del mapa con Leaflet y del panel. Usa `textContent`, nunca HTML crudo; descarta respuestas viejas si llega una más nueva; guarda el estado en la URL |
| `web/vendor/leaflet/` | Leaflet 1.9.4 incluido en el repo (no depende de una CDN) |

### `models/` (lo que carga la app)

| Archivo | Qué es |
|---|---|
| `*.pt` | Pesos de las 9 redes de la v5 en float16 (U0, U0+hr, U0+cold, U0+ema, RX, RX+ema, LI, LI+ema, DE) |
| `*_spec.json` | Configuración de cada red: tipo, ancho y qué features usa |
| `*_norms.npz` | Medias y desviaciones con que se normalizó cada entrada en el entrenamiento |
| `ensemble.json` | Lista de redes, pesos por familia y λ de la corrección de sesgo |
| `sesgo.npz` | Sesgo sistemático por (hora del día, celda, variable), medido fuera de muestra |
| `calibracion.json` | Error esperado según el desacuerdo entre redes (3 niveles por variable) y el detector "fuera de lo conocido" (media, covarianza y umbral) |

### `tools/` (utilidades del equipo)

| Archivo | Uso |
|---|---|
| `exportar_modelo.py` | `--pesos weights_v5 --sesgo v5_sesgo.npz`: arma `models/` desde la salida del notebook de Kaggle |
| `verificar_paridad.py` | `--ckpt v5_ckpt`: corre cada red de `models/` sobre el test y la compara con lo que guardó el notebook. Es la prueba de que la app usa el mismo modelo |
| `calibrar.py` | `--val v4_ckpt`: recalcula `calibracion.json` con las predicciones de validación |
| `compat_check.py` | Compara el GFS de Open-Meteo (24–25 jun 2024) con el X oficial. Sesgo ≈ 0 y correlación ≈ 1 = la entrada en vivo es la misma |

### `train/` (entrenamiento, se corre en Kaggle con GPU T4 ×2)

| Archivo | Qué hace |
|---|---|
| `01_v3.ipynb` | 4 linajes × 6 semillas → `v3_salida.zip` (incluye `v3_preds_por_linaje.npz`) |
| `02_v4_1.ipynb` | Recetas y linajes adicionales → `v4_salida.zip` y los checkpoints (`v4_respaldo2.zip`) |
| `03_v5.ipynb` | Bagging masivo (230 redes) + corrección de sesgo, usando las salidas de 01 y 02 → `submission_v5.csv` y `weights_v5/` |
| `submission_notebook.ipynb` | **Pendiente:** encadena 01 → 02 → 03, como exige la plantilla |
| `starter_notebook.ipynb` | El original del reto (referencia) |

### `data/` y `docs/`

- `data/`: la data oficial de Kaggle. No se sube a GitHub.
- `docs/`: capturas de la app para el README.

---

## 4. Cómo fluye una consulta

```
Usuario toca la chacra
  → app.js llama /api/pronostico?lat&lon
    → server.corrida(): ¿hay corrida en memoria?  no → gfs_forecast (o data/ en demo) → rancha.predecir()
         → modelo.Downscaler.predict(): features → 9 redes → promedio por familia → − λ·sesgo → (h, 70, 35, 4)
    → rancha.analizar(): celda → indicadores, ventanas, confianza, fuera de lo conocido
  ← JSON → app.js pinta el panel
  → app.js llama /api/mapa?capa&fuente&k → PNG sobre Leaflet
```

---

## 5. Posibles mejoras

### Rápidas (horas)

- **Precargar al iniciar** la corrida de hoy y una fecha demo, para que la primera consulta no tarde ~20 s.
- **Mensaje de "calculando…"** más visible en el panel mientras corre el modelo.
- **Más comunidades** en la lista (con coordenadas verificadas) y una búsqueda por nombre.
- **Botón "Compartir"** que copie la URL con la chacra elegida.
- **Leyenda de la capa Diferencia** con texto ("más frío que el GFS" / "más cálido").

### Del modelo y la confianza

- **Calibrar la confianza con más datos fuera de muestra** (los modelos origen de la v5) y por horizonte (6 h no es igual que 72 h).
- **Más redes en la app:** hoy usa 9 de 250. Guardar más pesos en el notebook acercaría la app al score de la submission (~0.004 de diferencia).
- **Detector "fuera de lo conocido" espacial**, que mire patrones y no solo medias y desviaciones.
- **Reentrenar con datos de la temporada de lluvias** cuando existan (fuera de la competencia), para que la app sea más confiable en diciembre.

### Del producto

- **Calibrar los umbrales de rancha** con SENAMHI e INIA, o adaptar modelos andinos como LATEBLIGHT, validado en Perú.
- **Historial de 7 días:** la rancha depende de lo que ya pasó, no solo del pronóstico.
- **Elegir el fungicida** para usar su tiempo real sin lluvia (está en la etiqueta).
- **Alertas sin abrir la app:** WhatsApp o Telegram, SMS y audio en **quechua**.
- **Otras decisiones con el mismo modelo:** heladas por zona, plagas por calor acumulado, altura de la isoterma 0 °C (lluvia o nieve) para vigilar quebradas.
- **Validación con agricultores y extensionistas** de la zona.

### De despliegue

- Publicarlo en un servidor (Render, Railway, Hugging Face Spaces o una VM) con `static.npz` incluido, previo permiso de los organizadores para distribuir la data.
- **Caché compartido del GFS** que se refresque solo cada 1–6 h, respetando los límites de Open-Meteo (~5,000 llamadas por hora; cada descarga completa usa ~221).
- **PWA** (instalable y con funcionamiento offline del último pronóstico) para zonas con poca señal.
- Pruebas automáticas (`pytest`) de `rancha.analizar()` y de los endpoints.

---

## 6. Estado al cierre (8 dic, ~19:45)

| Tema | Estado |
|---|---|
| Kaggle | Mejores envíos: 0.50828 (`submission_sesgo_025.csv`) y 0.50733 (v5). Marcar ambos como finales |
| App | Lista con los pesos de la v5; probada en modo demo en celular y PC |
| Pendiente de verificar | Modo en vivo y `tools/compat_check.py` (necesitan internet) |
| Pendiente de entregar | `submission_notebook.ipynb`, score del modelo de la app (`submission_app_9redes.csv`), nombres y video en README y reporte, repo público, video y formulario |
