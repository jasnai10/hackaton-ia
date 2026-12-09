# 🥔 Rancha Alerta 3 km

**Hackathon IA PUCP 2026 · DSC PUCP × IA-PUCP** · Repositorio: https://github.com/jasnai10/hackaton-ia

**Para quién:** productores de papa del Callejón de Huaylas y la Cordillera Negra (Áncash).

**Qué hace:** marcas tu chakra en un mapa y la app te dice, para los próximos 3 días:

1. si vienen **condiciones meteorológicas favorables para la rancha** (tizón tardío), con un semáforo por día;
2. las **mejores horas para aplicar**: viento suave, sin lluvia, temperatura y humedad adecuadas;
3. **qué tan seguro está el modelo**, y un aviso cuando el clima del día se aleja de lo que el modelo conoce (año de El Niño).

Todo sale de **nuestro modelo de la competencia**: el pronóstico global GFS (27 km, Open-Meteo) entra al modelo y sale un mapa de **3 km** de humedad, temperatura y viento. Así se distingue el fondo del valle de la ladera de cada comunidad.

| 🎥 Video pitch | 👥 Integrantes |
|---|---|
| **[pegar link del video]** | Paul Munayco, Jair Aguilera, Piero Oropeza, Nilton Condori |

| Celular: mapa + resumen | Celular: detalle | PC: global 27 km vs modelo 3 km |
|---|---|---|
| ![](docs/movil_mapa.png) | ![](docs/movil_detalle.png) | ![](docs/pc_gfs.png) |

---

## Instalar y ejecutar (5 minutos)

```bash
git clone https://github.com/jasnai10/hackaton-ia.git && cd hackaton-ia
python -m venv .venv && source .venv/bin/activate        # Windows: .venv\Scripts\activate
pip install -r requirements.txt

# Data oficial de la competencia en data/ (no se sube al repo)
kaggle competitions download -c hackathon-ia-pucp-2026
unzip hackathon-ia-pucp-2026.zip -d data/

uvicorn app.server:app --host 0.0.0.0 --port 8000
```

1. Abre **http://localhost:8000**. Desde el celular, en la misma Wi-Fi: `http://<ip-de-tu-pc>:8000`.
2. **Toca tu chakra** en el mapa, o elígela en la lista.
3. **Sin internet:** marca *"Demo con datos 2024"* al pie del panel, o abre `http://localhost:8000/?demo=2024-03-05&lat=-9.582&lon=-77.708`.

En consola, sin interfaz: `python app/rancha.py --lat -9.28 --lon -77.65` (agrega `--offline 2024-03-05` para el demo).

**App Android nativa** (el modelo corre en el celular, con tutorial, español y quechua): carpeta `android/`. Los pasos para abrirla en Android Studio están en [COMO_CORRER.md](COMO_CORRER.md).

---

## Estructura del repositorio

| Ruta | Contenido |
|---|---|
| `train/submission_notebook.ipynb` | **Notebook de entrega** (ver abajo) |
| `train/01_v3.ipynb`, `02_v4_1.ipynb`, `03_v5.ipynb` | Las tres etapas de entrenamiento que encadena el notebook de entrega |
| `train/artefactos/` | Salidas del entrenamiento final: predicción de cada familia de redes y sesgo por celda y hora |
| `models/` | **Pesos del modelo final** (los mismos que carga la app) |
| `app/` | Producto: `server.py` (FastAPI), `modelo.py` (inferencia), `rancha.py` (reglas), `web/` (interfaz) y `gfs_forecast.py` (oficial del reto) |
| `android/` | App Android nativa (Kotlin + Jetpack Compose + ONNX Runtime) |
| `tools/` | Exportar pesos, verificar paridad app vs Kaggle, calibrar la confianza, exportar a ONNX, comparar Open-Meteo con el X oficial |
| `REPORTE_PRODUCTO.md` | Las 6 preguntas del reporte |
| `COMO_CORRER.md`, `HANDOFF.md`, `PLATAFORMA.md`, `REFACTOR_ANDROID.md` | Guías y documentación del equipo |

---

## El modelo

**Ensamble de cuatro arquitecturas** que aprenden la corrección del GFS interpolado hacia el WRF de 3 km:

- U-Net
- U-Net con mezcla de expertos
- DeepESD
- LIIF

Son **250 redes en la submission final**: 100 de la familia U-Net y 50 de cada una de las otras tres. El ensamble pesa 45 % la familia U-Net y 18.3 % cada una de las otras. Al final se aplica una **corrección del sesgo sistemático** por celda, variable y hora del día (λ = 0.25).

| Submission | Leaderboard público |
|---|---|
| **Final: v5** (250 redes + corrección de sesgo) | **0.50733** |
| Modelo de la app (9 redes de `models/`) | [completar] |
| Recorrido: v3 · v4.1 · mezcla v3+v4 · mezcla con sesgo | 0.50464 · 0.50276 · 0.50567 · 0.50828 |

### Notebook reproducible: `train/submission_notebook.ipynb`

- Usa solo la data oficial (`data/`), con semillas fijas y rutas relativas. Las salidas quedaron guardadas, y corre en Kaggle (GPU T4 ×2) o en Colab.
- **`MODO = "entrenar"` (por defecto):** entrena todo desde la data oficial, encadenando `01 → 02 → 03` (~10 h en Kaggle T4 ×2), y genera `submission.csv`.
- **`MODO = "reproducir"`:** en minutos y en CPU, regenera la submission final a partir de las salidas guardadas del entrenamiento. Sale **idéntica a la enviada**, y el notebook lo verifica con el md5.
- Además corre las 9 redes de `models/` y genera `submission_modelo_app.csv`.
- Al reentrenar, el no determinismo de las GPU hace que el resultado sea equivalente (±0.001), no idéntico bit a bit.

### Pesos (`models/`)

- 9 redes de la versión final, una por receta, en float16 y **solo los pesos** (sin el estado del optimizador).
- Más `ensemble.json` (pesos por familia y λ), `sesgo.npz` y `calibracion.json`.
- Cada archivo pesa menos de 100 MB: el mayor, `DE.pt`, pesa 69 MB; ~120 MB en total.
- Copia en la nube: [pegar link de Google Drive o Hugging Face, opcional].

**La app carga estos mismos pesos.** `app/modelo.py` reproduce las features, normalizaciones y arquitecturas del entrenamiento. `python tools/verificar_paridad.py --ckpt <checkpoints>` lo comprueba contra las predicciones del notebook (diferencia ≈ 0.0005 de RMSE/CLIM). Usar 9 redes en lugar de 250 cuesta ~0.004 de score.

---

## Claves y datos externos

- **Ninguna clave de API en el código.** Open-Meteo no necesita clave. El token de Kaggle, que los notebooks usan solo para el envío automático, se lee de la variable de entorno `KAGGLE_API_TOKEN` (Kaggle Secrets).
- El modelo se entrenó **solo con la data oficial**. En el producto, Open-Meteo es solo la entrada del modelo (el GFS de hoy) y la fuente de la lluvia.

---

## Límites

- **Es un indicador meteorológico, no un diagnóstico.** Los umbrales de rancha (criterios Hutton) vienen del Reino Unido y están adaptados a la altura; falta calibrarlos con SENAMHI o INIA.
- **El modelo no predice lluvia:** la lluvia viene del GFS.
- **Entrenado con febrero–junio de 2024:** en diciembre y con un Niño extraordinario puede degradarse, y la app lo avisa.
- **Las ventanas de aplicación son orientativas:** manda la etiqueta del producto.

Más detalle en [REPORTE_PRODUCTO.md](REPORTE_PRODUCTO.md).

## Referencias

- Bases y plantilla del reto: Hackathon IA PUCP 2026. Carhuancho et al. (2025), *Artificial Intelligence in Geosciences*, 6, 100143.
- AHDB / James Hutton Institute, *Hutton Criteria* (alerta de tizón tardío).
- OMAFRA (Ontario), *How weather conditions affect spray applications*.
- ENFEN, comunicados oficiales 2026 sobre El Niño Costero.
