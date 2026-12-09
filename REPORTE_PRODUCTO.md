# Reporte del producto · [Nombre del equipo]

**Integrantes:** [Nombre 1], [Nombre 2], [Nombre 3], [Nombre 4]
**Producto:** Rancha Alerta 3 km — se ejecuta en local, ver [README](README.md) (`uvicorn app.server:app --port 8000`). Web responsive, para celular y PC
**Video pitch:** [link]

---

## 1. ¿Qué modelo o arquitectura usaron?

Un **ensamble de cuatro arquitecturas distintas** que predicen el *residuo* WRF − GFS interpolado (normalizado por la climatología de cada variable):

- **U-Net** sobre la grilla de 3 km, con el GFS interpolado en t−2…t+2, relieve (altura, pendientes, latitud y longitud), armónicos de la hora y, en algunas variantes, el GFS de t−24 o índices de "aire frío" del relieve.
- **U-Net + mezcla de 4 expertos**, con un codificador del GFS completo (17×13) que elige qué experto pesa más.
- **DeepESD**: CNN sobre el GFS completo + capa densa a la grilla de 3 km.
- **LIIF**: función implícita que consulta el GFS codificado en cada punto de 3 km.

Cada arquitectura se entrena con muchas semillas y con todos los datos (*bagging*); el ensamble promedia por familia (U-Net 45 %, las otras 3 se reparten el resto). Al final, una **corrección de sesgo** por celda, variable y hora del día (un cuarto del error sistemático medido fuera de muestra).

**Validación:** corte temporal (entrenar hasta el 15 de junio, evaluar 16–30 de junio) y un backtest más exigente (entrenar feb–abr, evaluar junio). Pérdida: MSE del residuo normalizado. AdamW + OneCycle, precisión mixta, 2 GPU T4.

Lo que aprendimos en el leaderboard: elegir variantes por validación sobreajusta (0.50276); promediar más modelos ayuda (0.50567); la corrección de sesgo con λ = 0.25 ayuda (0.50828).

| | |
|---|---|
| Arquitectura | Ensamble: U-Net, U-Net + expertos, DeepESD, LIIF + corrección de sesgo |
| Parámetros / tamaño de los pesos | Por red: U-Net 4.4 M, U-Net + expertos 4.9 M, DeepESD 34.7 M, LIIF 0.6 M. 9 redes en `models/` (float16, ~120 MB) |
| Score en el leaderboard público | 0.50828 (mezcla v3+v4 con sesgo) · 0.50733 (v5, 250 redes) · modelo de la app (9 redes): [completar] |
| Score en tu validación local | 0.50 (16–30 jun) · 0.36 (backtest jun) |
| Tiempo de inferencia (24 h de pronóstico) y hardware | ~5 s en CPU de 2 núcleos (9 redes); ~20 s para las 100 h que usa la app (26 h de contexto + 76 h de pronóstico) |

## 2. ¿Para quién es y qué problema le resuelve?

Para el **productor de papa** del Callejón de Huaylas y la Cordillera Negra. La **rancha** (*Phytophthora infestans*) es la enfermedad que más daña la papa en la sierra y se dispara con humedad alta sostenida; el ENFEN prevé un El Niño Costero de intensidad extraordinaria hasta febrero de 2027, con lluvias sobre lo normal en la sierra occidental.

Hoy el agricultor decide cuándo aplicar fungicida mirando el cielo o un pronóstico de 27 km que mezcla el fondo del valle con la puna. Con la app sabe, para **su** celda de 3 km: si en los próximos 3 días vienen condiciones favorables para la rancha y en qué horas el clima permite aplicar sin que el viento se lleve el producto o la lluvia lo lave.

## 3. ¿Cuál es la propuesta de valor del producto?

**Aplicar a tiempo y no en vano**: anticipar los periodos favorables para la rancha en su chacra y elegir una hora en que la aplicación no se desperdicie. Menos aplicaciones inútiles y menos producto perdido por lluvia o viento.

## 4. ¿Por qué tu producto es diferente a algo usual?

- **Resolución de chacra, no de región:** el GFS da casi el mismo valor a dos chacras del mismo valle; el modelo distingue el fondo de valle de la ladera. La app lo muestra lado a lado ("dos chacras, un mismo GFS").
- **Separa el riesgo de la acción:** un indicador para la rancha y otro para la ventana de aplicación; la app nunca da una orden.
- **Sabe cuándo no sabe:** muestra el error esperado según el acuerdo entre las redes (calibrado fuera de muestra) y avisa cuando el GFS del día se aleja de las condiciones de entrenamiento, algo clave en un Niño extraordinario.

## 5. ¿Cómo usa el producto la salida de tu modelo?

1. `gfs_forecast.py` (oficial) baja el GFS actual de Open-Meteo: 26 h pasadas (contexto para t−24) + 76 h de pronóstico, grilla 17×13.
2. `app/modelo.py` arma **las mismas features** del entrenamiento y corre los **mismos pesos** de Kaggle (`tools/verificar_paridad.py` lo comprueba contra las predicciones guardadas por el notebook).
3. Salen mapas 70×35 de RH, T, U, V por hora; la app toma la celda de la chacra.
4. Reglas: horas con RH ≥ 90 % y temperatura mínima (criterios Hutton, adaptados a la altura) → condiciones para la rancha; viento 3–10 km/h, T < 30 °C, RH > 50 % y sin lluvia → ventana de aplicación. **Usa las cuatro salidas del modelo.**
5. Otras fuentes alrededor: la **lluvia** horaria del GFS (el modelo no la predice).
6. Confianza: dispersión entre familias de redes → error histórico fuera de muestra (3 niveles); distancia de Mahalanobis del GFS del día frente al de entrenamiento.

## 6. Limitaciones y próximos pasos

- **Indicador meteorológico, no diagnóstico.** Los criterios Hutton se calibraron en el Reino Unido. Siguiente paso: calibrar con SENAMHI (que ya trabajó pronósticos de rancha) e INIA, o adaptar modelos andinos como LATEBLIGHT.
- **Humedad relativa ≠ mojado foliar**, y el error del modelo en humedad (±6–7 %) importa cerca del umbral de 90 %: la app cuenta también las horas "posibles".
- **Viento:** el error (±2.5–5 km/h) es comparable a la ventana ideal; las ventanas en el límite se marcan para verificar en campo.
- **Cambio de condiciones:** entrenado con feb–jun 2024. La relación relieve-atmósfera depende del régimen (estabilidad, nubosidad), así que en diciembre y con El Niño puede degradarse. La confianza calibrada tiene una relación moderada con el error (correlación 0.19–0.31): es una señal, no una garantía.
- **Con más tiempo:** historial de 7 días, alertas por WhatsApp o SMS y en quechua, elegir el fungicida para usar su tiempo real sin lluvia, y validar con agricultores y extensionistas.
