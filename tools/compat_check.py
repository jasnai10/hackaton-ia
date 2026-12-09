"""
Prueba de compatibilidad: ¿el GFS que baja gfs_forecast.py es igual al X oficial de Kaggle?

Uso (desde la raíz del repo, con data/train.npz descargado y requests instalado):
    python tools/compat_check.py
"""
import sys
from pathlib import Path

import numpy as np

APP = Path(__file__).resolve().parents[1] / "app"
sys.path.insert(0, str(APP))
from gfs_forecast import get_gfs_forecast, VARS

tr = np.load(APP.parent / "data" / "train.npz")
X_of, t_of = tr["X"], tr["times"].astype(str)

X_om, t_om = get_gfs_forecast(start_date="2024-06-24", end_date="2024-06-25")
pos = {t: i for i, t in enumerate(t_of)}
comunes = [(i, pos[t]) for i, t in enumerate(t_om) if t in pos]
if not comunes:
    raise SystemExit("No hay horas en común entre Open-Meteo y train.npz")
a = X_om[[i for i, _ in comunes]]
b = X_of[[j for _, j in comunes]]
print(f"Horas comparadas: {len(comunes)} ({t_om[comunes[0][0]]} a {t_om[comunes[-1][0]]} UTC)\n")
print(f"{'var':<4} {'sesgo (OM-oficial)':>18} {'RMSE':>8} {'max |dif|':>10} {'correlación':>12}")
for v, name in enumerate(VARS):
    d = a[..., v] - b[..., v]
    c = np.corrcoef(a[..., v].ravel(), b[..., v].ravel())[0, 1]
    print(f"{name:<4} {d.mean():>18.3f} {np.sqrt((d ** 2).mean()):>8.3f} {np.abs(d).max():>10.3f} {c:>12.4f}")
# misma orientación: la correlación por fila debe ser alta sin invertir filas
inv = np.corrcoef(a[..., 1].ravel(), b[:, ::-1, :, 1].ravel())[0, 1]
print(f"\nCorrelación de T si se invierten las filas (debe ser MENOR que la normal): {inv:.4f}")
