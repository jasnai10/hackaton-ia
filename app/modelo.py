"""
Rancha Alerta 3 km · motor del modelo (inferencia).

Carga los MISMOS pesos entrenados en Kaggle (carpeta models/) y convierte el GFS
17x13 de gfs_forecast.py en mapas de 3 km (70x35) de RH, T, U y V.
Las features, normalizaciones y arquitecturas son copia exacta de las del notebook de
entrenamiento (train/), para que la salida sea la misma que generó la submission.
"""
import json
from pathlib import Path

import numpy as np
import pandas as pd
import torch
import torch.nn as nn
import torch.nn.functional as F
from scipy.ndimage import map_coordinates, uniform_filter, maximum_filter, gaussian_filter

CLIM = np.array([25.360, 2.0652, 2.6776, 2.0876], dtype=np.float32)
VARS = ["RH", "T", "U", "V"]
PADH, PADW = 72, 40
CLIM_T = torch.tensor(CLIM).view(1, 4, 1, 1)
# Se completan con configurar(static) antes de crear modelos
NY = NX = P = GY = GX = G = None
RR = CC = W_INTERP = STAT = COLD = None


def configurar(static):
    """Prepara la grilla, la interpolación GFS->WRF y las features estáticas (igual que en el entrenamiento)."""
    global NY, NX, P, GY, GX, G, RR, CC, W_INTERP, STAT, COLD
    dem = static["dem"].astype(np.float32)
    wlat, wlon, glat, glon = static["wrf_lats"], static["wrf_lons"], static["gfs_lats"], static["gfs_lons"]
    NY, NX = dem.shape; P = NY * NX; GY, GX = len(glat), len(glon); G = GY * GX

    def frac_idx(target, src):
        idx = np.arange(len(src), dtype=float)
        return np.interp(target, src[::-1], idx[::-1]) if src[0] > src[-1] else np.interp(target, src, idx)
    RR, CC = np.meshgrid(frac_idx(wlat, glat), frac_idx(wlon, glon), indexing="ij")
    W_INTERP = np.zeros((P, G), np.float32)
    for g in range(G):
        b = np.zeros(G, np.float32); b[g] = 1
        W_INTERP[:, g] = map_coordinates(b.reshape(GY, GX), [RR.ravel(), CC.ravel()], order=1, mode="nearest")
    lat2 = np.repeat(wlat[:, None], NX, 1).ravel(); lon2 = np.repeat(wlon[None, :], NY, 0).ravel()
    gy, gx = np.gradient(dem)
    STAT = np.stack([dem.ravel(), lat2, lon2, gy.ravel(), gx.ravel()], 1).astype(np.float32)
    tpi = [dem - uniform_filter(dem, k) for k in (3, 7, 15)]
    vdep = maximum_filter(gaussian_filter(dem, 2), 9) - dem
    COLD = np.stack([*tpi, vdep], 2).reshape(P, 4).astype(np.float32)


def interp(X):
    return np.einsum("pg,ngv->npv", W_INTERP, X.reshape(len(X), G, 4), optimize=True).astype(np.float32)


def build(X, times):
    """Features por hora. X: (H, 17, 13, 4) en unidades físicas, fila 0 = norte. times: 'YYYYMMDDHH' UTC."""
    tt = pd.to_datetime(pd.Series(times), format="%Y%m%d%H"); pos = {t: i for i, t in enumerate(tt)}
    def lag(k):
        out = np.arange(len(tt))
        for i, t in enumerate(tt):
            for kk in (range(k, 0, -1) if k > 0 else range(k, 0)):
                j = pos.get(t + pd.Timedelta(hours=kk))
                if j is not None: out[i] = j; break
        return out
    L = {k: lag(k) for k in (-24, -2, -1, 1, 2)}
    I0 = interp(X); h = np.array([int(s[-2:]) for s in times]); a = 2 * np.pi * h / 24
    H = np.stack([np.sin(a), np.cos(a), np.sin(2 * a), np.cos(2 * a)], 1).astype(np.float32)
    raw = X[:, ::-1]
    Craw = np.concatenate([raw[L[-2]], raw[L[-1]], raw, raw[L[1]], raw[L[2]]], 3)
    OH = np.eye(8, dtype=np.float32)[h // 3]
    return dict(I0=I0, Im=I0[L[-1]], Ip=I0[L[1]], Im2=I0[L[-2]], Ip2=I0[L[2]], I24=I0[L[-24]], H=H, OH=OH, hrs=h,
                dm=X.mean((1, 2)), Craw=Craw)


def pad(t): return F.pad(t, (0, PADW - NX, 0, PADH - NY), mode="replicate")


def grid_arr(Fd, sp, cm):
    N = len(Fd["H"])
    parts = [Fd["Im2"], Fd["Im"], Fd["I0"], Fd["Ip"], Fd["Ip2"], np.broadcast_to(STAT[None], (N, P, 5)),
             np.broadcast_to(Fd["H"][:, None], (N, P, 4)), np.broadcast_to(Fd["dm"][:, None], (N, P, 4))]
    if sp["clim"]: parts.append(cm[Fd["hrs"]])
    if sp["cold"]: parts.append(np.broadcast_to(COLD[None], (N, P, 4)))
    if sp["hr"]: parts += [np.broadcast_to(Fd["OH"][:, None], (N, P, 8)), Fd["I24"]]
    return np.concatenate(parts, 2).reshape(N, NY, NX, -1).transpose(0, 3, 1, 2).astype(np.float32)


def ctx_arr(Fd):
    c = Fd["Craw"].transpose(0, 3, 1, 2)
    return np.concatenate([c, np.broadcast_to(Fd["H"][:, :, None, None], (len(c), 4, GY, GX))], 1).astype(np.float32)


USES = {"U0": ("grid",), "DE": ("ctx",), "LI": ("grid", "ctx"), "RX": ("grid", "ctx")}


def block(ci, co):
    return nn.Sequential(nn.Conv2d(ci, co, 3, padding=1), nn.GroupNorm(8, co), nn.GELU(),
                         nn.Conv2d(co, co, 3, padding=1), nn.GroupNorm(8, co), nn.GELU())
class UNet(nn.Module):
    def __init__(self, cin, cctx=0, w=48, drop=0.1):
        super().__init__(); self.cctx = cctx
        self.e1, self.e2, self.e3 = block(cin, w), block(w, 2 * w), block(2 * w, 4 * w)
        if cctx:
            self.ctx = nn.Sequential(nn.Conv2d(cctx, 64, 3, padding=1), nn.GroupNorm(8, 64), nn.GELU(),
                                     nn.Conv2d(64, 128, 3, padding=1), nn.GroupNorm(8, 128), nn.GELU(),
                                     nn.AdaptiveAvgPool2d((PADH // 8, PADW // 8)))
        self.mid = nn.Sequential(block(4 * w + (128 if cctx else 0), 8 * w), nn.Dropout2d(drop))
        self.u3, self.d3 = nn.ConvTranspose2d(8 * w, 4 * w, 2, 2), block(8 * w, 4 * w)
        self.u2, self.d2 = nn.ConvTranspose2d(4 * w, 2 * w, 2, 2), block(4 * w, 2 * w)
        self.u1, self.d1 = nn.ConvTranspose2d(2 * w, w, 2, 2), block(2 * w, w)
        self.out = nn.Conv2d(w, 4, 1)
    def forward(self, x, c=None):
        with torch.autocast(device_type='cuda', dtype=torch.float16, enabled=x.is_cuda):
            e1 = self.e1(x); e2 = self.e2(F.max_pool2d(e1, 2)); e3 = self.e3(F.max_pool2d(e2, 2)); m = F.max_pool2d(e3, 2)
            if self.cctx: m = torch.cat([m, self.ctx(c)], 1)
            m = self.mid(m)
            d3 = self.d3(torch.cat([self.u3(m), e3], 1)); d2 = self.d2(torch.cat([self.u2(d3), e2], 1))
            return self.out(self.d1(torch.cat([self.u1(d2), e1], 1)))
class RXNet(UNet):
    def __init__(self, cin, cctx, w=48, K=4, drop=0.1):
        super().__init__(cin, cctx=cctx, w=w, drop=drop); self.K = K; self.out = nn.Conv2d(w, 4 * K, 1)
        self.gate = nn.Sequential(nn.AdaptiveAvgPool2d(1), nn.Flatten(), nn.Linear(128, 64), nn.GELU(), nn.Linear(64, K))
    def forward(self, x, c):
        with torch.autocast(device_type='cuda', dtype=torch.float16, enabled=x.is_cuda):
            e1 = self.e1(x); e2 = self.e2(F.max_pool2d(e1, 2)); e3 = self.e3(F.max_pool2d(e2, 2))
            cf = self.ctx(c); m = self.mid(torch.cat([F.max_pool2d(e3, 2), cf], 1))
            d3 = self.d3(torch.cat([self.u3(m), e3], 1)); d2 = self.d2(torch.cat([self.u2(d3), e2], 1))
            h = self.out(self.d1(torch.cat([self.u1(d2), e1], 1)))
            g = torch.softmax(self.gate(cf).float(), 1)
            return (h.view(len(x), self.K, 4, *h.shape[-2:]).float() * g[:, :, None, None, None]).sum(1)
class DeepESD(nn.Module):
    def __init__(self, cin, drop=0.3):
        super().__init__()
        self.conv = nn.Sequential(nn.Conv2d(cin, 64, 3, padding=1), nn.GELU(), nn.Conv2d(64, 64, 3, padding=1), nn.GELU(),
                                  nn.Conv2d(64, 16, 3, padding=1), nn.GELU())
        self.drop = nn.Dropout(drop); self.dense = nn.Linear(16 * GY * GX, 4 * NY * NX)
    def forward(self, c):
        with torch.autocast(device_type='cuda', dtype=torch.float16, enabled=c.is_cuda):
            z = self.dense(self.drop(self.conv(c).flatten(1))).view(-1, 4, NY, NX)
            return F.pad(z, (0, PADW - NX, 0, PADH - NY))
def liif_grid():
    fr = (GY - 1) - RR; gx_ = CC / (GX - 1) * 2 - 1; gy_ = fr / (GY - 1) * 2 - 1
    off = np.stack([fr - np.round(fr), CC - np.round(CC)], 0); pw = ((0, PADH - NY), (0, PADW - NX))
    grid = np.stack([np.pad(gx_, pw, mode='edge'), np.pad(gy_, pw, mode='edge')], -1).astype(np.float32)
    offs = np.stack([np.pad(o, pw, mode='edge') for o in off], 0).astype(np.float32)
    return torch.from_numpy(grid), torch.from_numpy(offs)
class ResB(nn.Module):
    def __init__(self, c): super().__init__(); self.b = nn.Sequential(nn.Conv2d(c, c, 3, padding=1), nn.GELU(), nn.Conv2d(c, c, 3, padding=1))
    def forward(self, x): return x + self.b(x)
class LIIF(nn.Module):
    def __init__(self, cin_grid, cctx, fe=64, hid=256):
        super().__init__(); g, o = liif_grid(); self.register_buffer('grid', g[None]); self.register_buffer('offs', o[None])
        self.enc = nn.Sequential(nn.Conv2d(cctx, fe, 3, padding=1), nn.GELU(), *[ResB(fe) for _ in range(6)])
        self.dec = nn.Sequential(nn.Conv2d(cin_grid + fe + 2, hid, 1), nn.GELU(), nn.Conv2d(hid, hid, 1), nn.GELU(),
                                 nn.Conv2d(hid, 128, 1), nn.GELU(), nn.Conv2d(128, 4, 1))
    def forward(self, x, c):
        with torch.autocast(device_type='cuda', dtype=torch.float16, enabled=x.is_cuda):
            f = self.enc(c)
            s = F.grid_sample(f.float(), self.grid.expand(len(x), -1, -1, -1), mode='bilinear', align_corners=True)
            return self.dec(torch.cat([x, s.to(x.dtype), self.offs.expand(len(x), -1, -1, -1).to(x.dtype)], 1))
def make_model(sp, xs):
    k = sp['kind']
    if k == 'U0': return UNet(xs[0].shape[1], w=sp['w'], drop=sp['drop'])
    if k == 'DE': return DeepESD(xs[0].shape[1], drop=max(sp['drop'], 0.3))
    if k == 'LI': return LIIF(xs[0].shape[1], xs[1].shape[1], fe=sp['fe'], hid=sp['hid'])
    if k == 'RX': return RXNet(xs[0].shape[1], xs[1].shape[1], w=sp['w'], K=sp['K'], drop=sp['drop'])


# ---------------------------------------------------------------------------
class Downscaler:
    """Ensamble de los modelos de Kaggle + corrección de sesgo. Todo en CPU."""

    def __init__(self, models_dir, static):
        self.dir = Path(models_dir)
        configurar(static)
        self.static = static
        cfg = json.load(open(self.dir / "ensemble.json"))
        self.cfg = cfg
        self.fw = cfg["family_weights"]
        self.lam = float(cfg.get("lambda", 0.0))
        b = self.dir / cfg.get("bias_file", "sesgo.npz")
        self.BH = np.load(b)["BH"].astype(np.float32) if b.exists() else np.zeros((8, P, 4), np.float32)
        self.members = []
        for m in cfg["members"]:
            sp = json.load(open(self.dir / m["spec"]))
            z = np.load(self.dir / m["norms"])
            norms = {"cm": z["cm"] if "cm" in z.files else None,
                     "pxs": torch.from_numpy(z["pxs"]) if "pxs" in z.files else None}
            for u in ("grid", "ctx"):
                if f"{u}_0" in z.files: norms[u] = (z[f"{u}_0"], z[f"{u}_1"])
            self.members.append(dict(name=m["name"], family=m["family"], weight=float(m.get("weight", 1.0)),
                                     sp=sp, norms=norms, file=m["file"], model=None))

    def _model(self, mb, xs):
        if mb["model"] is None:
            mdl = make_model(mb["sp"], xs)
            sd = torch.load(self.dir / mb["file"], map_location="cpu")
            mdl.load_state_dict({k: v.float() if v.is_floating_point() else v for k, v in sd.items()})
            mb["model"] = mdl.eval()
        return mb["model"]

    def _prep(self, sp, norms, Fd):
        xs = []
        for u in USES[sp["kind"]]:
            a = grid_arr(Fd, sp, norms["cm"]) if u == "grid" else ctx_arr(Fd)
            a = (a - norms[u][0]) / norms[u][1]
            t = torch.from_numpy(np.ascontiguousarray(a, dtype=np.float32)); xs.append(pad(t) if u == "grid" else t)
        base = torch.from_numpy(np.ascontiguousarray(Fd["I0"].reshape(-1, NY, NX, 4).transpose(0, 3, 1, 2)))
        return xs, base

    @torch.no_grad()
    def predict_members(self, X, times, Fd=None, bs=32):
        Fd = Fd if Fd is not None else build(np.asarray(X, np.float32), np.asarray(times).astype(str))
        out = {}
        for mb in self.members:
            xs, base = self._prep(mb["sp"], mb["norms"], Fd)
            mdl = self._model(mb, xs); outs = []
            for i in range(0, len(base), bs):
                o = mdl(*[x[i:i + bs] for x in xs]).float()
                if mb["norms"]["pxs"] is not None: o = o * mb["norms"]["pxs"]
                outs.append(o[:, :, :NY, :NX])
            y = (torch.cat(outs) * CLIM_T + base).numpy().transpose(0, 2, 3, 1)  # (N, NY, NX, 4)
            out[mb["name"]] = y
        return out, Fd

    def predict(self, X, times):
        """Devuelve dict con: Y (N,70,35,4) final, fam (familia -> pred), gfs (interp. bilineal del GFS), hrs."""
        times = np.asarray(times).astype(str)
        mem, Fd = self.predict_members(X, times)
        acc, w = {}, {}
        for mb in self.members:
            f = mb["family"]; acc[f] = acc.get(f, 0) + mem[mb["name"]] * mb["weight"]; w[f] = w.get(f, 0) + mb["weight"]
        fam = {f: acc[f] / w[f] for f in acc}
        tot = sum(self.fw[f] for f in fam)
        E = sum(fam[f] * self.fw[f] for f in fam) / tot
        hrs = Fd["hrs"]
        E = E - self.lam * self.BH[hrs // 3].reshape(len(hrs), NY, NX, 4)
        E[..., 0] = np.clip(E[..., 0], 0, 100)
        gfs = Fd["I0"].reshape(-1, NY, NX, 4)
        return dict(Y=E, fam=fam, gfs=gfs, hrs=hrs, times=times, members=mem)
