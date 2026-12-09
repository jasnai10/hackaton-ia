"""
Arma la carpeta models/ (lo que carga la app) a partir de la salida del notebook de Kaggle.

    python tools/exportar_modelo.py --pesos ruta/weights_v5 --sesgo ruta/v5_sesgo.npz

Copia los pesos (.pt), sus specs y normalizaciones, y escribe models/ensemble.json con los
mismos pesos por familia y la misma corrección de sesgo que usa el notebook final.
"""
import argparse, json, shutil
from pathlib import Path
import numpy as np

ap = argparse.ArgumentParser()
ap.add_argument("--pesos", required=True, help="carpeta weights_v4/ o weights_v5/ del notebook")
ap.add_argument("--sesgo", required=True, help="npz con BH (v5_sesgo.npz) o Bh")
ap.add_argument("--salida", default=str(Path(__file__).resolve().parents[1] / "models"))
ap.add_argument("--u0", type=float, default=0.45)
ap.add_argument("--lam", type=float, default=0.25)
ap.add_argument("--version", default="v5")
a = ap.parse_args()
src, out = Path(a.pesos), Path(a.salida); out.mkdir(parents=True, exist_ok=True)
members = []
for sp in sorted(src.glob("*_spec.json")):
    tag = sp.name[:-len("_spec.json")]
    if not (src / f"{tag}.pt").exists(): continue
    name = tag.replace("_", "+", 1) if "_" in tag else tag
    for suf in (".pt", "_spec.json", "_norms.npz"):
        shutil.copy(src / f"{tag}{suf}", out / f"{tag}{suf}")
    members.append(dict(name=name, family=name.split("+")[0], weight=1.0,
                        file=f"{tag}.pt", spec=f"{tag}_spec.json", norms=f"{tag}_norms.npz"))
z = np.load(a.sesgo); BH = z["BH"] if "BH" in z.files else z["Bh"]
np.savez_compressed(out / "sesgo.npz", BH=BH.astype(np.float32))
rest = (1 - a.u0) / 3
cfg = dict(version=a.version, members=members, family_weights={"U0": a.u0, "RX": rest, "LI": rest, "DE": rest},
           **{"lambda": a.lam}, bias_file="sesgo.npz")
json.dump(cfg, open(out / "ensemble.json", "w"), indent=2)
print(f"{len(members)} modelos exportados a {out}: " + ", ".join(m["name"] for m in members))
