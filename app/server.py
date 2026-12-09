"""
Rancha Alerta 3 km · servidor web (FastAPI) + interfaz HTML/JS (mapa primero, responsive).

    uvicorn app.server:app --port 8000          (desde la raíz del repo)
    → abrir http://localhost:8000   (en el celular: http://<ip-de-tu-pc>:8000)

Atajo para demos sin internet: http://localhost:8000/?demo=2024-03-05&lat=-9.722&lon=-77.456
"""
import base64
import io
import json
import sys
import threading
import time
from datetime import timedelta
from pathlib import Path

import numpy as np
from fastapi import FastAPI, HTTPException, Query
from fastapi.responses import FileResponse, JSONResponse
from fastapi.staticfiles import StaticFiles

APP = Path(__file__).resolve().parent
sys.path.insert(0, str(APP))
import rancha as R  # noqa: E402
from modelo import Downscaler  # noqa: E402

LUGARES = {  # coordenadas aproximadas de referencia
    "Carhuaz": (-9.281, -77.646), "Huaraz": (-9.527, -77.528), "Yungay": (-9.139, -77.745),
    "Caraz": (-9.048, -77.810), "Recuay": (-9.722, -77.456), "Marcará": (-9.328, -77.604),
    "Pira (Cordillera Negra)": (-9.582, -77.708),
}
TTL_VIVO = 3 * 3600   # el GFS se actualiza 4 veces al día: refrescar cada 3 h basta (límites de Open-Meteo)

STATIC = dict(np.load(R.RAIZ / "data" / "static.npz"))
DS = Downscaler(R.RAIZ / "models", STATIC)
CAL = json.load(open(R.RAIZ / "models" / "calibracion.json"))
_cache, _lock = {}, threading.Lock()

app = FastAPI(title="Rancha Alerta 3 km")
app.mount("/static", StaticFiles(directory=APP / "web"), name="static")


def corrida(demo):
    """Corre el modelo una vez por fuente de datos y la guarda en memoria."""
    key = demo or "vivo"
    with _lock:
        c = _cache.get(key)
        if c and (demo or time.time() - c["t"] < TTL_VIVO):
            return c
        if demo:
            X, t, *_ = R.cargar(demo)
        else:
            from gfs_forecast import get_gfs_forecast
            X, t = get_gfs_forecast(forecast_hours=76, past_hours=R.PASADO, cache_path=str(APP / "gfs_cache.npz"))
        if len(t) < R.PASADO + 24:
            raise RuntimeError("El GFS descargado tiene muy pocas horas")
        res, Xf = R.predecir(DS, X, t)
        c = dict(res=res, X=Xf, t=time.time())
        _cache[key] = c
        return c


def obtener(demo):
    try:
        return corrida(demo)
    except Exception as e:  # sin internet, límite de la API, fecha fuera de rango
        raise HTTPException(503, f"No se pudo obtener el pronóstico ({type(e).__name__}). Prueba el modo demo.")


def etiqueta(t_utc):
    d = R.a_lima(t_utc)
    return f"{R.DIAS[d.weekday()]} {d.day:02d} · {d:%H}:00"


@app.get("/")
def inicio():
    return FileResponse(APP / "web" / "index.html")


@app.get("/api/meta")
def meta():
    la, lo = STATIC["wrf_lats"], STATIC["wrf_lons"]
    return dict(lugares=LUGARES, limites=[[float(la.min()), float(lo.min())], [float(la.max()), float(lo.max())]],
                version=DS.cfg.get("version", ""), redes=len(DS.members))


@app.get("/api/pronostico")
def pronostico(lat: float = Query(...), lon: float = Query(...), demo: str | None = None):
    c = obtener(demo)
    res, Xf = c["res"], c["X"]
    lluvia = None if demo else R.lluvia_gfs(lat, lon, res["times"])
    out = R.analizar(res, Xf, STATIC, CAL, lat, lon, lluvia)
    if "error" in out:
        raise HTTPException(422, out["error"])
    nivel = max((d["nivel"] for d in out["dias"]), key=["bajo", "medio", "alto"].index, default="bajo")
    f24 = out["filas"][:24]
    i, j = out["celda"]
    return dict(
        cabecera=out["cabecera"], mensaje=out["mensaje"], nivel=nivel, celda=[i, j], altitud=round(out["altitud"]),
        dias=[dict(dia=f"{R.DIAS[d['fecha'].weekday()]} {d['fecha'].day:02d}", nivel=d["nivel"], texto=d["texto"],
                   horas_rh90=int(d["horas_rh90"]), tmin=round(float(d["tmin"]), 1)) for d in out["dias"]],
        ventanas=[dict(texto=f"{R.DIAS[v['inicio'].weekday()]} {v['inicio'].day:02d}, {v['inicio']:%H}:00 a {v['fin']:%H}:00",
                       confiable=bool(v["confiable"])) for v in out["ventanas"][:6]],
        confianza=out["confianza"], fuera_de_lo_conocido=round(out["fuera_de_lo_conocido"], 2),
        error=dict(T=round(float(np.mean([f["err_T"] for f in f24])), 1), RH=round(float(np.mean([f["err_RH"] for f in f24]))),
                   viento=round(float(np.mean([f["err_v"] for f in f24])), 1)),
        lluvia=out["lluvia_disponible"],
        comparacion=dict(
            tmin_modelo=round(float(min(f["T"] for f in f24)), 1), tmin_gfs=round(float(min(f["T_gfs"] for f in f24)), 1),
            rh90_modelo=int(sum(f["RH"] >= 90 for f in f24)), rh90_gfs=int(sum(f["RH_gfs"] >= 90 for f in f24)),
            viento_modelo=round(float(np.mean([f["viento"] for f in f24])), 1),
            viento_gfs=round(float(np.mean([f["viento_gfs"] for f in f24])), 1)),
        horas=[dict(h=f"{R.DIAS[f['hora'].weekday()]} {f['hora']:%H}h", T=round(float(f["T"]), 1), RH=int(round(f["RH"])),
                    v=round(float(f["viento"]), 1), ll=f["lluvia"]) for f in out["filas"]],
        demo=demo)


CAPAS = {"rancha": ("Horas con humedad ≥ 90 % en 24 h", "horas"), "T": ("Temperatura", "°C"),
         "RH": ("Humedad", "%"), "viento": ("Viento", "km/h")}


def _campo(A, capa):
    if capa == "T": return A[..., 1] - 273.15
    if capa == "RH": return A[..., 0]
    return np.hypot(A[..., 2], A[..., 3]) * 3.6


def _leyenda(cmap):
    import matplotlib
    matplotlib.use("Agg")
    import matplotlib.pyplot as plt
    rgba = plt.get_cmap(cmap)(np.linspace(0, 1, 256))[None].repeat(8, 0)
    buf = io.BytesIO(); plt.imsave(buf, rgba, format="png"); return base64.b64encode(buf.getvalue()).decode()


def _png(Z, cmap, vmin, vmax):
    import matplotlib
    matplotlib.use("Agg")
    import matplotlib.pyplot as plt
    rgba = plt.get_cmap(cmap)(np.clip((Z - vmin) / max(vmax - vmin, 1e-6), 0, 1))
    rgba[..., 3] = np.where(np.isnan(Z), 0, 0.78)
    buf = io.BytesIO(); plt.imsave(buf, rgba, format="png"); return base64.b64encode(buf.getvalue()).decode()


@app.get("/api/mapa")
def mapa(capa: str = "rancha", fuente: str = "modelo", k: int = 0, demo: str | None = None):
    if capa not in CAPAS or fuente not in ("modelo", "gfs", "dif"):
        raise HTTPException(400, "capa o fuente inválida")
    c = obtener(demo); res, Xf = c["res"], c["X"]
    n = len(res["times"]); k = int(np.clip(k, 0, n - 1))
    la, lo = STATIC["wrf_lats"], STATIC["wrf_lons"]; dla, dlo = (la[1] - la[0]) / 2, (lo[1] - lo[0]) / 2
    bounds = [[float(la.min() - dla), float(lo.min() - dlo)], [float(la.max() + dla), float(lo.max() + dlo)]]
    if capa == "rancha":
        sl = slice(k, min(k + 24, n))
        mod = (res["Y"][sl, ..., 0] >= 90).sum(0).astype(float)
        gfs_fino = (res["gfs"][sl, ..., 0] >= 90).sum(0).astype(float)
        gfs_grueso = (Xf[sl, ..., 0] >= 90).sum(0).astype(float)
        vmin, vmax, cmap = 0.0, 24.0, "YlOrRd"
    else:
        mod, gfs_fino, gfs_grueso = _campo(res["Y"][k], capa), _campo(res["gfs"][k], capa), _campo(Xf[k], capa)
        vmin, vmax = float(np.nanpercentile(mod, 2)), float(np.nanpercentile(mod, 98))
        cmap = {"T": "RdYlBu_r", "RH": "YlGnBu", "viento": "viridis"}[capa]
    if fuente == "modelo":
        Z = mod[::-1]                                         # fila 0 = sur → imagen con norte arriba
    elif fuente == "dif":
        Z = (mod - gfs_fino)[::-1]; m = float(np.nanmax(np.abs(Z))) or 1.0
        vmin, vmax, cmap = -m, m, "RdBu_r"
    else:                                                     # GFS de 27 km tal cual (fila 0 = norte)
        gla, glo = STATIC["gfs_lats"], STATIC["gfs_lons"]
        Z = gfs_grueso
        bounds = [[float(gla.min() - .125), float(glo.min() - .125)], [float(gla.max() + .125), float(glo.max() + .125)]]
    return JSONResponse(dict(png=_png(Z, cmap, vmin, vmax), bounds=bounds, vmin=round(vmin, 1), vmax=round(vmax, 1),
                             titulo=CAPAS[capa][0], unidad=CAPAS[capa][1], leyenda=_leyenda(cmap),
                             hora=etiqueta(res["times"][k]), horas=n))
