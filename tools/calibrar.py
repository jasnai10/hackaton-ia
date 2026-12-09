"""
Calibra la confianza con predicciones FUERA DE MUESTRA (validación temporal: modelos entrenados
hasta el 15 de junio, evaluados del 16 al 30) y arma el detector de condiciones fuera de lo conocido.

    python tools/calibrar.py --val ruta/v4_ckpt      (archivos <modelo>__VAL__<semilla>.npz)

Escribe models/calibracion.json.
"""
import argparse, glob, json, os, sys
from pathlib import Path
import numpy as np, pandas as pd
RAIZ = Path(__file__).resolve().parents[1]
ap = argparse.ArgumentParser(); ap.add_argument("--val", required=True); ap.add_argument("--u0", type=float, default=0.45); a = ap.parse_args()

tr = np.load(RAIZ / "data" / "train.npz"); X, Y, t = tr["X"].astype(np.float32), tr["Y"].astype(np.float32), tr["times"].astype(str)
TT = pd.to_datetime(pd.Series(t), format="%Y%m%d%H"); h = np.array([int(s[-2:]) for s in t])
vm = (TT >= TT.max() - pd.Timedelta(days=15)).values; e = h[vm] % 3 == 0
Yv = Y[vm][e].reshape(e.sum(), -1, 4)

fam = {}
for f in glob.glob(os.path.join(a.val, "*__VAL__*.npz")):
    name = os.path.basename(f).split("__")[0]; k = name.split("+")[0]
    fam.setdefault(k, []).append(np.load(f)["p"].astype(np.float32))
fam = {k: np.mean(v, 0) for k, v in fam.items()}
rest = (1 - a.u0) / 3; FW = {"U0": a.u0, "RX": rest, "LI": rest, "DE": rest}
E = sum(fam[k] * FW[k] for k in fam) / sum(FW[k] for k in fam)
def ws(A): return np.hypot(A[..., 2], A[..., 3]) * 3.6     # km/h
F = np.stack([fam[k] for k in sorted(fam)])
spread = {"RH": F[..., 0].std(0), "T": F[..., 1].std(0), "VIENTO": np.stack([ws(x) for x in F]).std(0)}
err = {"RH": np.abs(E[..., 0] - Yv[..., 0]), "T": np.abs(E[..., 1] - Yv[..., 1]), "VIENTO": np.abs(ws(E) - ws(Yv))}
cal = {}
for v in spread:
    s, er = spread[v].ravel(), err[v].ravel()
    q = np.quantile(s, [1 / 3, 2 / 3]); b = np.digitize(s, q)
    cal[v] = dict(cortes=q.round(4).tolist(),
                  error_medio=[round(float(er[b == i].mean()), 3) for i in range(3)],
                  error_p90=[round(float(np.quantile(er[b == i], 0.9)), 3) for i in range(3)],
                  correlacion=round(float(np.corrcoef(s, er)[0, 1]), 3))
    print(v, cal[v])

def ood_feats(X): return np.concatenate([X.mean((1, 2)), X.std((1, 2))], 1)
f = ood_feats(X); mu = f.mean(0); C = np.cov(f.T) + 1e-6 * np.eye(f.shape[1]); Ci = np.linalg.inv(C)
d = np.einsum("ni,ij,nj->n", f - mu, Ci, f - mu); thr = float(np.quantile(d, 0.99))
te = np.load(RAIZ / "data" / "test.npz")["X"].astype(np.float32); ft = ood_feats(te)
dt = np.einsum("ni,ij,nj->n", ft - mu, Ci, ft - mu)
print(f"OOD: umbral p99 entrenamiento = {thr:.1f} | horas del test (jul-ago) por encima: {100*(dt>thr).mean():.0f}%")
json.dump(dict(confianza=cal, ood=dict(media=mu.tolist(), cov_inv=Ci.tolist(), umbral=thr,
               nota="Distancia de Mahalanobis sobre media y desviación espacial de RH, T, U, V del GFS de entrada"),
               fuente="Predicciones fuera de muestra: entrenadas hasta el 15-jun-2024, evaluadas 16 al 30-jun-2024"),
          open(RAIZ / "models" / "calibracion.json", "w"), indent=1)
