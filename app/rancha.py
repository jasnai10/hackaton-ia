"""
Rancha Alerta 3 km · de los mapas del modelo a la información para el agricultor.

Dos indicadores SEPARADOS para la chacra:
  1. Condiciones meteorológicas favorables para la rancha (humedad y temperatura del modelo).
  2. Ventanas meteorológicas favorables para aplicar (viento, temperatura y humedad del modelo
     + lluvia del GFS, que el modelo no predice).
Más la confianza: error histórico fuera de muestra según el acuerdo entre modelos, y un aviso
cuando el GFS de hoy se aleja de las condiciones de entrenamiento.

Uso por consola (sin interfaz):
    python app/rancha.py --lat -9.28 --lon -77.65
    python app/rancha.py --lat -9.28 --lon -77.65 --offline 2024-07-10   # sin internet, con el test oficial
"""
import argparse
import json
import sys
from datetime import datetime, timedelta
from pathlib import Path

import numpy as np

APP = Path(__file__).resolve().parent
RAIZ = APP.parent
sys.path.insert(0, str(APP))

PASADO = 26   # horas pasadas que se descargan solo como contexto del modelo (t-24, t-2, t-1)
DIAS = ["lun", "mar", "mié", "jue", "vie", "sáb", "dom"]

# Umbrales, con su fuente (ver REPORTE_PRODUCTO.md)
RH_ALTA = 90.0           # % · criterios Hutton (AHDB / James Hutton Institute, 2017)
HORAS_RH = 6             # h por día con RH >= 90 % (Hutton); 5 h = "casi" (near miss)
TMIN_HUTTON = 10.0       # °C mínima diaria (Hutton); 9 °C = "casi". Calibrado en Reino Unido.
VIENTO_MIN, VIENTO_MAX = 3.2, 9.6     # km/h · brisa ligera ideal para aplicar (OMAFRA, Ontario)
T_MAX_APLIC, RH_MIN_APLIC = 30.0, 50.0  # °C, % · guías de tecnología de aplicación
LLUVIA_MM = 0.2          # mm/h que cuentan como lluvia
HORAS_SIN_LLUVIA = 4     # h sin lluvia después de aplicar (orientativo: depende de la etiqueta)
HORA_INI, HORA_FIN = 6, 17   # horas de luz (hora de Lima) en que se considera aplicar


def a_lima(t_utc):
    return datetime.strptime(str(t_utc), "%Y%m%d%H") - timedelta(hours=5)


def celda(static, lat, lon):
    """Índices (fila, col) de la celda de 3 km más cercana. Fila 0 = sur."""
    la, lo = static["wrf_lats"], static["wrf_lons"]
    if not (la.min() - 0.02 <= lat <= la.max() + 0.02 and lo.min() - 0.02 <= lon <= lo.max() + 0.02):
        return None
    return int(np.abs(la - lat).argmin()), int(np.abs(lo - lon).argmin())


def lluvia_gfs(lat, lon, times):
    """Lluvia horaria del GFS (Open-Meteo) en el punto: otra fuente de datos alrededor del modelo."""
    import requests
    try:
        r = requests.get("https://api.open-meteo.com/v1/forecast", timeout=30, params=dict(
            latitude=lat, longitude=lon, hourly="precipitation", models="gfs_global", timezone="GMT",
            past_hours=26, forecast_hours=96))
        r.raise_for_status(); h = r.json()["hourly"]
        m = {s.replace("-", "").replace("T", "")[:10]: v for s, v in zip(h["time"], h["precipitation"])}
        return np.array([m.get(t, np.nan) if m.get(t) is not None else np.nan for t in times], dtype=float)
    except Exception:
        return None


def confianza(cal, var, spread):
    c = cal["confianza"][var]; b = int(np.digitize(spread, c["cortes"]))
    return b, c["error_medio"][b], c["error_p90"][b]


def fuera_de_lo_conocido(cal, X):
    o = cal["ood"]; mu, Ci = np.array(o["media"]), np.array(o["cov_inv"])
    f = np.concatenate([X.mean((1, 2)), X.std((1, 2))], 1) - mu
    d = np.einsum("ni,ij,nj->n", f, Ci, f)
    return d > o["umbral"], d


def analizar(res, X_gfs, static, cal, lat, lon, lluvia=None, horas=72):
    """res: salida de Downscaler.predict. Devuelve un dict con todo lo que muestra la app."""
    rc = celda(static, lat, lon)
    if rc is None:
        return dict(error="La ubicación está fuera de la zona del modelo (Callejón de Huaylas y Cordillera Negra).")
    i, j = rc
    times = res["times"]
    sel = np.arange(min(len(times), horas))
    Y, G = res["Y"][sel, i, j], res["gfs"][sel, i, j]
    T, RH = Y[:, 1] - 273.15, Y[:, 0]
    WS = np.hypot(Y[:, 2], Y[:, 3]) * 3.6
    Tg, RHg, WSg = G[:, 1] - 273.15, G[:, 0], np.hypot(G[:, 2], G[:, 3]) * 3.6
    F = np.stack([f[sel, i, j] for f in res["fam"].values()])
    spr = dict(RH=F[:, :, 0].std(0), T=F[:, :, 1].std(0), VIENTO=np.hypot(F[:, :, 2], F[:, :, 3]).std(0) * 3.6)
    conf = {v: [confianza(cal, v, s) for s in spr[v]] for v in spr}
    ood, _ = fuera_de_lo_conocido(cal, X_gfs[sel])
    lima = [a_lima(t) for t in times[sel]]
    lluvia = lluvia[sel] if lluvia is not None else None

    filas = []
    for k, d in enumerate(lima):
        filas.append(dict(hora=d, T=T[k], RH=RH[k], viento=WS[k], T_gfs=Tg[k], RH_gfs=RHg[k], viento_gfs=WSg[k],
                          lluvia=None if lluvia is None or np.isnan(lluvia[k]) else float(lluvia[k]),
                          err_T=conf["T"][k][1], err_RH=conf["RH"][k][1], err_v=conf["VIENTO"][k][1],
                          nivel=(conf["T"][k][0] + conf["RH"][k][0] + conf["VIENTO"][k][0]) / 3, ood=bool(ood[k])))

    # 1) Condiciones favorables para la rancha, por día (hora de Lima)
    dias = {}
    for f in filas:
        dias.setdefault(f["hora"].date(), []).append(f)
    resumen = []
    for dte, fs in dias.items():
        if len(fs) < 18: continue      # día incompleto en el horizonte
        h90 = sum(f["RH"] >= RH_ALTA for f in fs)
        h90_posible = sum(f["RH"] + f["err_RH"] >= RH_ALTA for f in fs)
        tmin = min(f["T"] for f in fs)
        resumen.append(dict(fecha=dte, horas_rh90=h90, horas_rh90_posibles=h90_posible, tmin=tmin,
                            hutton_dia=h90 >= HORAS_RH and tmin >= TMIN_HUTTON,
                            casi=h90 >= HORAS_RH - 1 or (h90 >= 3 and h90_posible >= HORAS_RH)))
    for k, r in enumerate(resumen):
        vecino = (k > 0 and resumen[k - 1]["hutton_dia"]) or (k + 1 < len(resumen) and resumen[k + 1]["hutton_dia"])
        if r["hutton_dia"] and vecino:
            r["nivel"], r["texto"] = "alto", "Condiciones muy favorables (criterio Hutton completo: 2 días seguidos)"
        elif r["horas_rh90"] >= HORAS_RH:
            r["nivel"], r["texto"] = "medio", f"Humedad muy alta {r['horas_rh90']} h; mínima {r['tmin']:.0f} °C (criterio adaptado a la altura)"
        elif r["casi"]:
            r["nivel"], r["texto"] = "medio", "Cerca del umbral de humedad: vigilar"
        else:
            r["nivel"], r["texto"] = "bajo", "Condiciones poco favorables"

    # 2) Ventanas meteorológicas para aplicar
    ok = []
    for k, f in enumerate(filas):
        luz = HORA_INI <= f["hora"].hour <= HORA_FIN
        viento_ok = VIENTO_MIN <= f["viento"] <= VIENTO_MAX
        seguro = VIENTO_MIN <= f["viento"] - f["err_v"] / 2 and f["viento"] + f["err_v"] / 2 <= VIENTO_MAX
        if lluvia is None:
            seco = None
        else:
            nxt = [x["lluvia"] for x in filas[k:k + HORAS_SIN_LLUVIA + 1] if x["lluvia"] is not None]
            seco = all(v < LLUVIA_MM for v in nxt)
        cond = luz and viento_ok and f["T"] < T_MAX_APLIC and f["RH"] > RH_MIN_APLIC and seco is not False
        ok.append((cond, seguro, seco))
    ventanas, k = [], 0
    while k < len(filas):
        if ok[k][0]:
            s = k
            while k + 1 < len(filas) and ok[k + 1][0]: k += 1
            if k - s + 1 >= 2:
                ventanas.append(dict(inicio=filas[s]["hora"], fin=filas[k]["hora"] + timedelta(hours=1),
                                     confiable=all(ok[x][1] for x in range(s, k + 1)),
                                     lluvia_verificada=all(ok[x][2] is True for x in range(s, k + 1))))
        k += 1

    # 3) Mensaje (no es una orden: apoyo a la decisión)
    riesgo = [r for r in resumen if r["nivel"] != "bajo"]
    primero = riesgo[0]["fecha"] if riesgo else None
    antes = [v for v in ventanas if primero is None or v["inicio"].date() <= primero]
    def fmt(v): return f"{DIAS[v['inicio'].weekday()]} {v['inicio'].day:02d}, {v['inicio']:%H}:00 a {v['fin']:%H}:00"
    if riesgo:
        cab = f"Condiciones favorables para la rancha desde el {DIAS[primero.weekday()]} {primero.day:02d}"
        if antes:
            v = antes[0]
            msg = f"Ventana meteorológica favorable para aplicar: {fmt(v)}" + ("" if v["confiable"] else " (viento cerca del límite: verifica en campo)")
        else:
            msg = "No se identifica una ventana meteorológica favorable antes del periodo de riesgo. Revisa el cultivo y consulta a tu técnico."
    else:
        cab = "Condiciones poco favorables para la rancha en los próximos días"
        msg = "No hay una necesidad meteorológica de aplicar. Sigue vigilando el cultivo." + (f" Si igual necesitas aplicar, la mejor ventana es: {fmt(ventanas[0])}" if ventanas else "")
    nivel_conf = int(np.round(np.mean([f["nivel"] for f in filas[:24]])))
    return dict(celda=(i, j), altitud=float(static["dem"][i, j]), filas=filas, dias=resumen, ventanas=ventanas,
                cabecera=cab, mensaje=msg, fuera_de_lo_conocido=float(np.mean([f["ood"] for f in filas])),
                confianza=["alta", "media", "baja"][nivel_conf], lluvia_disponible=lluvia is not None)


def cargar(offline=None, horas=72):
    """Devuelve (X, times, static, ds, cal). offline='YYYY-MM-DD' usa el test oficial en vez de Open-Meteo."""
    from modelo import Downscaler
    static = dict(np.load(RAIZ / "data" / "static.npz"))
    if offline:
        fuente = "train.npz" if offline < "2024-07-01" else "test.npz"     # feb-jun: train · jul-ago: test
        te = np.load(RAIZ / "data" / fuente); X, t = te["X"].astype(np.float32), te["times"].astype(str)
        k0 = max(0, int(np.searchsorted(t, offline.replace("-", "") + "05")) - PASADO)
        X, t = X[k0:k0 + horas + PASADO + 4], t[k0:k0 + horas + PASADO + 4]
    else:
        from gfs_forecast import get_gfs_forecast
        X, t = get_gfs_forecast(forecast_hours=horas + 4, past_hours=PASADO, cache_path=str(APP / "gfs_cache.npz"))
    ds = Downscaler(RAIZ / "models", static)
    cal = json.load(open(RAIZ / "models" / "calibracion.json"))
    return X, t, static, ds, cal


def predecir(ds, X, t):
    """Corre el modelo sobre toda la serie (pasado + pronóstico) y devuelve solo desde la hora actual."""
    res = ds.predict(X, t); res.pop("members", None)
    k0 = PASADO if len(t) > PASADO + 6 else 0
    cut = lambda v: v[k0:] if isinstance(v, np.ndarray) else ({f: a[k0:] for f, a in v.items()} if isinstance(v, dict) else v)
    return {k: cut(v) for k, v in res.items()}, X[k0:]


if __name__ == "__main__":
    ap = argparse.ArgumentParser(description="Rancha Alerta 3 km (consola)")
    ap.add_argument("--lat", type=float, required=True); ap.add_argument("--lon", type=float, required=True)
    ap.add_argument("--offline", help="YYYY-MM-DD: usa data/test.npz en vez del GFS actual")
    a = ap.parse_args()
    X, t, static, ds, cal = cargar(a.offline)
    res, Xf = predecir(ds, X, t)
    ll = None if a.offline else lluvia_gfs(a.lat, a.lon, res["times"])
    out = analizar(res, Xf, static, cal, a.lat, a.lon, ll)
    if "error" in out: raise SystemExit(out["error"])
    print(f"Celda {out['celda']} · {out['altitud']:.0f} m · confianza {out['confianza']}")
    print(out["cabecera"]); print(out["mensaje"])
    for d in out["dias"]:
        print(f"  {d['fecha']}: {d['nivel']:<5} · {d['horas_rh90']} h con RH>=90 % · mín {d['tmin']:.1f} °C · {d['texto']}")
    print("Ventanas:", [f"{DIAS[v['inicio'].weekday()]} {v['inicio']:%d %H}h-{v['fin']:%H}h" for v in out["ventanas"]][:5])
    if out["fuera_de_lo_conocido"] > 0.3:
        print("Aviso: el GFS de estos días se aleja de las condiciones de entrenamiento: más incertidumbre.")
