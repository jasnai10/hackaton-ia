# Rancha Alerta 3 km · Visión de la plataforma

Documento de equipo: qué queremos que llegue a ser la plataforma, cuál es su objetivo y cómo se organiza el repositorio según lo que pide la plantilla oficial del reto.

---

## 1. Objetivo

**Ayudar al productor de papa del Callejón de Huaylas y la Cordillera Negra a decidir cuándo proteger su cultivo contra la rancha, con información de su propia chacra y no de una región de 27 km.**

- **Usuario concreto:** productor de papa de la zona del reto (Carhuaz, Yungay, Huaraz, Recuay, Caraz, Cordillera Negra), con celular.
- **Decisión real:** "¿Vienen días favorables para la rancha? Si es así, ¿en qué horas el clima me permite aplicar sin que el viento se lleve el producto o la lluvia lo lave?"
- **Contexto:** El Niño Costero de intensidad extraordinaria hasta febrero de 2027 (ENFEN), con lluvias sobre lo normal en la sierra occidental. La campaña de lluvias es ahora.
- **Por qué hace falta el modelo:** el GFS global da una sola cifra para el valle, la puna y el nevado. Nuestro modelo de Kaggle baja ese pronóstico a celdas de 3 km, donde sí se distingue la ladera de cada comunidad.

### Lo que la plataforma es y lo que no es

| Es | No es |
|---|---|
| Un apoyo a la decisión, basado en el clima previsto en la chacra | Un diagnóstico de la enfermedad ni una orden de fumigar |
| Honesto sobre su incertidumbre: dice cuándo no está seguro | Un pronóstico "perfecto" |
| Un uso real del modelo de Kaggle, de punta a punta | Una app de clima con el modelo como adorno |

---

## 2. Cómo funciona (de punta a punta)

```
 GFS actual (Open-Meteo)          Modelo de Kaggle (los mismos pesos)          Producto
 ───────────────────────          ───────────────────────────────────          ─────────────────────────
 gfs_forecast.py (oficial)   →    features iguales al entrenamiento     →     celda de la chacra
 grilla 17×13, 27 km              ensamble U-Net / U-Net+expertos /             │
 26 h pasadas + 76 h futuras      DeepESD / LIIF + corrección de sesgo          ├─ Condiciones para la rancha
                                  → mapas 70×35 de RH, T, U, V (3 km)            ├─ Ventanas para aplicar (+ lluvia GFS)
                                                                                ├─ Confianza (error esperado)
                                                                                └─ Aviso "fuera de lo conocido"
```

**Regla de las bases que respetamos:** el modelo se entrenó solo con la data oficial de Kaggle y en el producto se usa tal cual. El GFS de Open-Meteo es su entrada, nunca data para reentrenarlo. Todo lo demás (reglas agronómicas, lluvia, interfaz) va alrededor del modelo.

### Los tres indicadores

| Indicador | Qué usa del modelo | Regla (con fuente) |
|---|---|---|
| **Condiciones para la rancha** | Humedad y temperatura por hora | Criterios Hutton (AHDB / James Hutton Institute): 2 días seguidos con mínima ≥ 10 °C y ≥ 6 h con humedad ≥ 90 %. Adaptado a la altura: ≥ 6 h de humedad alta ya es nivel medio aunque la mínima sea menor |
| **Ventanas para aplicar** | Viento (U, V), temperatura, humedad | Viento 3–10 km/h (OMAFRA, Ontario), T < 30 °C, humedad > 50 %, horas de luz y sin lluvia del GFS en las 4 h siguientes |
| **Confianza** | Desacuerdo entre las 4 familias de redes | Error histórico medido fuera de muestra (16–30 jun 2024), en 3 niveles. Aparte, un aviso cuando el GFS del día se aleja del de entrenamiento (distancia de Mahalanobis) |

### Diseño: mapa primero, pantallas cortas

Web responsive con FastAPI + HTML/JS (Leaflet). Una sola pantalla:

1. **Mapa a pantalla completa** con la capa de 3 km (Rancha, Temperatura, Humedad o Viento), un deslizador de hora y el botón para alternar entre **Modelo 3 km**, **GFS 27 km** y **Diferencia**: la prueba visual de lo que aporta el modelo. Se toca la chacra en el mapa, se elige de una lista o se usa la ubicación del teléfono.
2. **Panel de la chacra:** abajo en el celular (se expande deslizando) y a la derecha en la PC. Mensaje principal, semáforo de 3 días, ventanas para aplicar y confianza. Lo demás va plegado: modelo vs GFS en la chacra, hora por hora y cómo funciona.

---

## 3. Estructura del repositorio (según la plantilla oficial)

La plantilla pide una estructura y una lista de entregables. Así queda cada punto:

```text
├── README.md                ← reescrito para el producto: qué hace, para quién, cómo correrlo, video, integrantes
├── REPORTE_PRODUCTO.md      ← las 6 preguntas del reporte
├── PLATAFORMA.md            ← este documento (visión del equipo)
├── requirements.txt         ← versiones de las librerías
├── .gitignore               ← excluye data/, pero deja pasar models/*.npz
├── data/                    ← la data de Kaggle (NO se sube): train.npz, test.npz, static.npz
│   └── README.md
├── train/                   ← entrenamiento reproducible, solo con data oficial
│   ├── submission_notebook.ipynb   ← EXIGIDO: encadena 01 → 02 → 03 y genera el submission.csv final
│   ├── 01_v3.ipynb                 ← 4 linajes × 6 semillas
│   ├── 02_v4_1.ipynb               ← recetas y linajes adicionales
│   ├── 03_v5.ipynb                 ← bagging masivo + corrección de sesgo → submission final + pesos
│   └── starter_notebook.ipynb      ← el original del reto (referencia)
├── models/                  ← EXIGIDO: los pesos del modelo final (los mismos que carga la app)
│   ├── *.pt                         ← pesos de cada red (float16, sin estado del optimizador)
│   ├── *_spec.json, *_norms.npz     ← configuración y normalizaciones de cada red
│   ├── ensemble.json                ← pesos por familia y λ de la corrección de sesgo
│   ├── sesgo.npz                    ← sesgo por hora, celda y variable
│   └── calibracion.json             ← confianza calibrada y detector "fuera de lo conocido"
├── app/                     ← EXIGIDO: el producto, que carga esos mismos pesos
│   ├── gfs_forecast.py              ← oficial del reto, sin cambios
│   ├── modelo.py                    ← inferencia: mismas features y arquitecturas del entrenamiento
│   ├── rancha.py                    ← indicadores y versión de consola
│   ├── server.py                    ← servidor FastAPI (API de pronóstico y de mapas)
│   ├── web/                         ← interfaz HTML/JS con Leaflet: mapa primero, responsive (celular y PC)
│   └── ejemplo_producto.py          ← el ejemplo original del reto (referencia)
├── tools/                   ← utilidades del equipo
│   ├── exportar_modelo.py           ← arma models/ desde la salida del notebook
│   ├── verificar_paridad.py         ← prueba que la app reproduce las predicciones de Kaggle
│   ├── calibrar.py                  ← calibra la confianza con predicciones fuera de muestra
│   └── compat_check.py              ← compara el GFS de Open-Meteo con el X oficial
└── docs/                    ← capturas para el README y el video
```

### Checklist de la plantilla

| Exigencia de la plantilla | Dónde se cumple | Estado |
|---|---|---|
| README reescrito: qué hace, para quién, instalación en pocos pasos, link al video, integrantes | `README.md` | Listo; faltan el link del video y los nombres |
| Notebook reproducible `train/submission_notebook.ipynb`: solo data oficial, semillas fijas, rutas relativas, salidas guardadas, corre en Kaggle o Colab | `train/` | **Pendiente:** armar el notebook que encadena 01 → 02 → 03 |
| Pesos del modelo en `models/` (solo pesos; si pasan de 100 MB, link a Drive o Hugging Face) | `models/` (~120 MB en total, cada archivo < 100 MB) | Listo: 9 redes de la v5 |
| Código del producto en `app/`, que carga esos mismos pesos | `app/modelo.py` lee `models/` | Listo |
| `requirements.txt` con versiones | Raíz | Listo |
| Ninguna clave de API en el código | Open-Meteo no usa clave; el token de Kaggle va en los Secrets de Kaggle | Listo |
| `REPORTE_PRODUCTO.md` con las 6 preguntas | Raíz | Listo; faltan nombres y score final |

### Los 4 entregables de las bases (hasta el martes 8, 23:59)

| | Entregable | Qué entregamos |
|---|---|---|
| A | 2 submissions finales en Kaggle | `submission_sesgo_025.csv` (0.50828) y la v5 |
| B | Repo público en GitHub | Este repositorio |
| C | Producto | README para correrlo en local (`uvicorn app.server:app --port 8000`) |
| D | Video de máximo 5 minutos, más demo que diapositivas | Guion abajo |

---

## 4. Cómo se garantiza que es "el mismo modelo"

Es un filtro previo del jurado ("el producto usa tu modelo"), así que lo dejamos demostrado:

1. El notebook final guarda los pesos de las redes y sus normalizaciones (`weights_v5/`).
2. `tools/exportar_modelo.py` los copia a `models/` sin modificarlos.
3. `app/modelo.py` reproduce las mismas features, normalizaciones y arquitecturas.
4. `tools/verificar_paridad.py` corre la app sobre el test oficial y la compara con lo que guardó el notebook. Con v4.1, la diferencia fue ≈ 0.0005 de RMSE/CLIM en RH, U y V, y ≈ 0.07 K en T por el redondeo de la referencia guardada.
5. `tools/compat_check.py` compara el GFS de Open-Meteo con el X oficial del entrenamiento.

**Matiz que debemos decir:** la submission final promedia muchas más redes que las que se guardan en `models/`. La app usa las redes guardadas (una por receta), con los mismos pesos por familia y la misma corrección de sesgo.

---

## 5. Hacia dónde puede crecer (después de la hackathon)

| Etapa | Qué se agrega | Por qué |
|---|---|---|
| Ahora (MVP) | Rancha + ventanas + confianza + mapa 3 km vs GFS | Demuestra el valor del modelo en una decisión real |
| Corto plazo | Historial de 7 días; elegir el fungicida para usar su tiempo real sin lluvia | La rancha depende de lo que ya pasó, y cada producto se lava distinto |
| Mediano plazo | Calibrar los umbrales con SENAMHI e INIA (o adaptar LATEBLIGHT, validado en los Andes) | Pasar de un criterio británico a uno local |
| Alcance | Alertas por WhatsApp o SMS, audio y quechua, sin necesidad de abrir la app | Llegar al agricultor con poca señal o poca costumbre digital |
| Otros cultivos y usos | Heladas por zona, plagas por calor acumulado, frontera de la lluvia y la nieve | El mismo modelo de 3 km sirve para otras decisiones |
| Despliegue | Servidor con caché del GFS cada 1–6 h (límites de Open-Meteo) | Muchos usuarios sin saturar la API |

---

## 6. Guion del video (máximo 5 minutos)

| Tiempo | Contenido |
|---|---|
| 0:00–0:30 | El problema: El Niño 2026, la rancha, y un GFS de 27 km que no distingue el valle de la puna |
| 0:30–1:15 | El modelo: GFS → 3 km, ensamble de 4 arquitecturas, score en Kaggle |
| 1:15–3:45 | **Demo:** elegir la chacra → mensaje y semáforo → mapa 3 km vs GFS y "dos chacras" → hora por hora → confianza. Si no hay internet: `?lugar=Recuay&demo=2024-03-05` |
| 3:45–4:30 | De punta a punta: los mismos pesos, la prueba de paridad y cómo correrlo |
| 4:30–5:00 | Límites (indicador, no diagnóstico; El Niño) y siguientes pasos |

---

## 7. Pendientes para hoy

| # | Tarea | Responsable |
|---|---|---|
| 1 | Correr `tools/compat_check.py` con Internet | [ ] |
| 2 | Probar el modo "Pronóstico de hoy" en una PC | [ ] |
| 3 | Cuando termine la v5: `exportar_modelo.py` y `verificar_paridad.py` | [ ] |
| 4 | Armar `train/submission_notebook.ipynb` (01 → 02 → 03) | [ ] |
| 5 | Subir el repo público y completar nombres, video y score | [ ] |
| 6 | Grabar y subir el video | [ ] |
| 7 | Marcar las 2 submissions finales en Kaggle y llenar el formulario de entregables | [ ] |
