"""
Verifica que la app usa EXACTAMENTE el modelo de Kaggle: corre cada miembro de models/ sobre el
test oficial (data/test.npz) y lo compara con la predicción que guardó el notebook de entrenamiento
(archivos FINAL__<modelo>__<semilla>.npy de la carpeta de checkpoints).

    python tools/verificar_paridad.py --ckpt ruta/v5_ckpt
"""
import argparse, glob, os, sys, time
from pathlib import Path
import numpy as np
RAIZ = Path(__file__).resolve().parents[1]; sys.path.insert(0, str(RAIZ / "app"))
from modelo import Downscaler, CLIM

ap = argparse.ArgumentParser(); ap.add_argument("--ckpt", required=True); a = ap.parse_args()
static = dict(np.load(RAIZ / "data" / "static.npz")); te = np.load(RAIZ / "data" / "test.npz")
X, t = te["X"].astype(np.float32), te["times"].astype(str)
ds = Downscaler(RAIZ / "models", static)
t0 = time.time(); mem, Fd = ds.predict_members(X, t); print(f"inferencia de {len(ds.members)} modelos x {len(t)} horas: {time.time()-t0:.0f} s (CPU)")
ev = Fd["hrs"] % 3 == 0
for name, y in mem.items():
    y = y[ev].reshape(ev.sum(), -1, 4)
    best = None
    for f in glob.glob(os.path.join(a.ckpt, f"FINAL__{glob.escape(name)}__*.npy")):
        ref = np.load(f).astype(np.float32)
        d = np.sqrt(((y - ref) ** 2).mean((0, 1))) / CLIM
        if best is None or d.mean() < best[0].mean(): best = (d, os.path.basename(f))
    if best is None: print(f"  {name}: sin archivo FINAL para comparar"); continue
    print(f"  {name:<8} vs {best[1]:<28} diferencia RMSE/CLIM por variable: " + " ".join(f"{v:.4f}" for v in best[0]))
