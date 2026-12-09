"""
Exporta TODO el pipeline del modelo (features + 9 redes + ensamble + sesgo) a un solo ONNX
para correrlo en el celular con ONNX Runtime, y verifica que da lo mismo que app/modelo.py.

    python tools/exportar_onnx.py            → android/app/src/main/assets/rancha3km.onnx + meta.json + demo_*.bin

Entrada del ONNX:  x [N, 6, 17, 13, 4]  (GFS en t-24, t-2, t-1, t, t+1, t+2; fila 0 = norte)
                   hora [N]              (hora UTC)
Salida:            y [N, 70, 35, 4], gfs [N, 70, 35, 4], spread [N, 70, 35, 3]   (fila 0 = sur)
"""
import json, math, struct, sys
from pathlib import Path
import numpy as np, torch, torch.nn as nn, torch.nn.functional as F

RAIZ = Path(__file__).resolve().parents[1]; sys.path.insert(0, str(RAIZ / "app"))
import modelo as M
import rancha as R

OUT = RAIZ / "android" / "app" / "src" / "main" / "assets"; OUT.mkdir(parents=True, exist_ok=True)
static = dict(np.load(RAIZ / "data" / "static.npz"))
ds = M.Downscaler(RAIZ / "models", static)


class PoolMat(nn.Module):
    """AdaptiveAvgPool2d con tamaños no divisibles, como producto de matrices (exportable a ONNX)."""
    def __init__(self, hin, win, hout, wout):
        super().__init__()
        def mat(n, m):
            A = np.zeros((m, n), np.float32)
            for i in range(m):
                s, e = math.floor(i * n / m), math.ceil((i + 1) * n / m); A[i, s:e] = 1.0 / (e - s)
            return torch.from_numpy(A)
        self.register_buffer("Ph", mat(hin, hout)); self.register_buffer("Pw", mat(win, wout))
    def forward(self, x):
        return torch.einsum("oh,nchw,pw->ncop", self.Ph, x, self.Pw)


class LinearMM(nn.Module):
    """Linear como MatMul con peso constante (así ONNX Runtime puede cuantizarlo a int8)."""
    def __init__(self, lin):
        super().__init__()
        self.register_buffer("Wt", lin.weight.detach().t().contiguous()); self.register_buffer("b", lin.bias.detach().clone())
    def forward(self, x):
        return torch.matmul(x, self.Wt) + self.b


def _rx_forward(self, x, c):
    e1 = self.e1(x); e2 = self.e2(F.max_pool2d(e1, 2)); e3 = self.e3(F.max_pool2d(e2, 2))
    cf = self.ctx(c); m = self.mid(torch.cat([F.max_pool2d(e3, 2), cf], 1))
    d3 = self.d3(torch.cat([self.u3(m), e3], 1)); d2 = self.d2(torch.cat([self.u2(d3), e2], 1))
    h = self.out(self.d1(torch.cat([self.u1(d2), e1], 1)))
    g = torch.softmax(self.gate(cf).float(), 1)
    return (h.reshape(-1, self.K, 4, h.shape[-2], h.shape[-1]).float() * g[:, :, None, None, None]).sum(1)


def _liif_forward(self, x, c):
    n = x.shape[0]
    f = self.enc(c)
    s = F.grid_sample(f.float(), self.grid.expand(n, -1, -1, -1), mode="bilinear", align_corners=True)
    return self.dec(torch.cat([x, s.to(x.dtype), self.offs.expand(n, -1, -1, -1).to(x.dtype)], 1))


M.RXNet.forward = _rx_forward      # mismas operaciones, sin fijar el tamaño del lote al exportar
M.LIIF.forward = _liif_forward


class Pipeline(nn.Module):
    def __init__(self):
        super().__init__()
        self.register_buffer("W", torch.from_numpy(M.W_INTERP))                  # (P, G)
        self.register_buffer("STAT", torch.from_numpy(M.STAT)); self.register_buffer("COLD", torch.from_numpy(M.COLD))
        self.register_buffer("BH", torch.from_numpy(ds.BH))                      # (8, P, 4)
        self.register_buffer("CLIM", torch.tensor(M.CLIM).view(1, 4, 1, 1))
        self.register_buffer("FLIP", torch.arange(M.GY - 1, -1, -1))
        self.lam = float(ds.lam)
        fams = sorted({m["family"] for m in ds.members}); self.fams = fams
        self.fw = [float(ds.fw[f]) for f in fams]
        self.nets = nn.ModuleList(); self.info = []
        dummy = M.build(np.zeros((30, M.GY, M.GX, 4), np.float32), np.array([f"20240101{h:02d}" for h in range(24)] + [f"20240102{h:02d}" for h in range(6)]))
        for k, mb in enumerate(ds.members):
            xs, _ = ds._prep(mb["sp"], mb["norms"], dummy)
            net = ds._model(mb, xs)
            if hasattr(net, "ctx"):
                net.ctx[-1] = PoolMat(M.GY, M.GX, M.PADH // 8, M.PADW // 8)
            if hasattr(net, "dense"):
                net.dense = LinearMM(net.dense)
            self.nets.append(net)
            nm = mb["norms"]
            for u in ("grid", "ctx"):
                if u in nm:
                    self.register_buffer(f"m{k}_{u}_mu", torch.from_numpy(nm[u][0].astype(np.float32)))
                    self.register_buffer(f"m{k}_{u}_sd", torch.from_numpy(nm[u][1].astype(np.float32)))
            self.info.append(dict(sp=mb["sp"], fam=fams.index(mb["family"]), uses=M.USES[mb["sp"]["kind"]]))

    def forward(self, x, hora):
        N = x.shape[0]; P, NY, NX = M.P, M.NY, M.NX
        I = torch.einsum("pg,nkgv->nkpv", self.W, x.reshape(N, 6, M.G, 4))       # (N, 6, P, 4)
        I24, Im2, Im, I0, Ip, Ip2 = (I[:, j] for j in range(6))
        a = 2 * math.pi * hora / 24
        H = torch.stack([torch.sin(a), torch.cos(a), torch.sin(2 * a), torch.cos(2 * a)], 1)
        b = torch.floor(hora / 3)
        OH = (b[:, None] == torch.arange(8, dtype=x.dtype)[None]).to(x.dtype)
        dm = x[:, 3].mean((1, 2))
        raw = torch.index_select(x, 2, self.FLIP)                                  # fila 0 = sur
        Craw = torch.cat([raw[:, 1], raw[:, 2], raw[:, 3], raw[:, 4], raw[:, 5]], -1).permute(0, 3, 1, 2)
        ctx = torch.cat([Craw, H[:, :, None, None].expand(N, 4, M.GY, M.GX)], 1)
        base = I0.reshape(N, NY, NX, 4).permute(0, 3, 1, 2)
        acc = [0.0] * len(self.fams); cnt = [0] * len(self.fams)
        for k, (net, inf) in enumerate(zip(self.nets, self.info)):
            sp = inf["sp"]; xs = []
            for u in inf["uses"]:
                if u == "grid":
                    parts = [Im2, Im, I0, Ip, Ip2, self.STAT[None].expand(N, P, 5), H[:, None].expand(N, P, 4), dm[:, None].expand(N, P, 4)]
                    if sp["cold"]: parts.append(self.COLD[None].expand(N, P, 4))
                    if sp["hr"]: parts += [OH[:, None].expand(N, P, 8), I24]
                    g = torch.cat(parts, 2).reshape(N, NY, NX, -1).permute(0, 3, 1, 2)
                    g = (g - getattr(self, f"m{k}_grid_mu")) / getattr(self, f"m{k}_grid_sd")
                    xs.append(F.pad(g, (0, M.PADW - NX, 0, M.PADH - NY), mode="replicate"))
                else:
                    xs.append((ctx - getattr(self, f"m{k}_ctx_mu")) / getattr(self, f"m{k}_ctx_sd"))
            o = net(*xs).float()[:, :, :NY, :NX] * self.CLIM + base
            f = inf["fam"]; acc[f] = acc[f] + o; cnt[f] += 1
        fam = [acc[i] / cnt[i] for i in range(len(self.fams))]
        E = sum(fm * w for fm, w in zip(fam, self.fw)) / sum(self.fw)
        bias = torch.index_select(self.BH, 0, b.long()).reshape(N, NY, NX, 4).permute(0, 3, 1, 2)
        E = E - self.lam * bias
        E = torch.cat([E[:, :1].clamp(0, 100), E[:, 1:]], 1)
        Fs = torch.stack(fam)                                                      # (F, N, 4, NY, NX)
        sp_rh = Fs[:, :, 0].std(0, unbiased=False); sp_t = Fs[:, :, 1].std(0, unbiased=False)
        sp_v = (torch.sqrt(Fs[:, :, 2] ** 2 + Fs[:, :, 3] ** 2) * 3.6).std(0, unbiased=False)
        return E.permute(0, 2, 3, 1), base.permute(0, 2, 3, 1), torch.stack([sp_rh, sp_t, sp_v], -1)


def windows(X, times):
    """Ventanas [t-24, t-2, t-1, t, t+1, t+2] con el mismo respaldo de huecos que el entrenamiento."""
    import pandas as pd
    tt = pd.to_datetime(pd.Series(times), format="%Y%m%d%H"); pos = {t: i for i, t in enumerate(tt)}
    def lag(k):
        out = np.arange(len(tt))
        for i, t in enumerate(tt):
            for kk in (range(k, 0, -1) if k > 0 else range(k, 0)):
                j = pos.get(t + pd.Timedelta(hours=kk))
                if j is not None: out[i] = j; break
        return out
    idx = [lag(-24), lag(-2), lag(-1), np.arange(len(times)), lag(1), lag(2)]
    return np.stack([X[i] for i in idx], 1).astype(np.float32), np.array([int(s[-2:]) for s in times], np.float32)


if __name__ == "__main__":
    pipe = Pipeline().eval()
    te = np.load(RAIZ / "data" / "test.npz"); X, t = te["X"].astype(np.float32), te["times"].astype(str)
    xw, hw = windows(X, t)
    sel = np.arange(30, 46)
    with torch.no_grad():
        y_pipe = pipe(torch.from_numpy(xw[sel]), torch.from_numpy(hw[sel]))[0].numpy()
    ref = ds.predict(X, t)["Y"][sel]
    d = np.sqrt(((y_pipe - ref) ** 2).mean((0, 1, 2))) / M.CLIM
    print("Pipeline torch vs app/modelo.py  RMSE/CLIM:", d.round(6))

    f32 = OUT / "rancha3km_f32.onnx"
    torch.onnx.export(pipe, (torch.from_numpy(xw[sel[:2]]), torch.from_numpy(hw[sel[:2]])), str(f32), dynamo=False,
                      input_names=["x", "hora"], output_names=["y", "gfs", "spread"], opset_version=17,
                      dynamic_axes={"x": {0: "n"}, "hora": {0: "n"}, "y": {0: "n"}, "gfs": {0: "n"}, "spread": {0: "n"}})
    import onnx, onnxruntime as ort
    from onnxruntime.quantization import quantize_dynamic, QuantType
    m = onnx.load(str(f32)); inits = {i.name: int(np.prod(i.dims)) for i in m.graph.initializer}
    big = [n.name for n in m.graph.node if n.op_type in ("MatMul", "Gemm") and any(inits.get(v, 0) > 5_000_000 for v in n.input)]
    print("nodos cuantizados a int8:", big)
    final = OUT / "rancha3km.onnx"
    quantize_dynamic(str(f32), str(final), nodes_to_quantize=big, op_types_to_quantize=["MatMul", "Gemm"], weight_type=QuantType.QInt8)
    f32.unlink(); [p.unlink() for p in OUT.glob("*.data")]
    s = ort.InferenceSession(str(final), providers=["CPUExecutionProvider"])
    y_onnx, g_onnx, sp_onnx = s.run(None, {"x": xw[sel], "hora": hw[sel]})
    d = np.sqrt(((y_onnx - ref) ** 2).mean((0, 1, 2))) / M.CLIM
    print(f"ONNX final ({final.stat().st_size/1e6:.0f} MB) vs app/modelo.py  RMSE/CLIM:", d.round(5), "| spread", sp_onnx.shape)

    # ---- meta.json (todo lo que Kotlin necesita además del ONNX) ----
    cal = json.load(open(RAIZ / "models" / "calibracion.json"))
    from server import LUGARES
    meta = dict(ny=M.NY, nx=M.NX, wrf_lats=static["wrf_lats"].astype(float).round(5).tolist(), wrf_lons=static["wrf_lons"].astype(float).round(5).tolist(),
                dem=static["dem"].astype(float).round(0).astype(int).ravel().tolist(), gfs_lats=np.round(np.arange(-7.25, -11.25 - 1e-9, -0.25), 2).tolist(),
                gfs_lons=np.round(np.arange(-79.0, -76.0 + 1e-9, 0.25), 2).tolist(), confianza=cal["confianza"], ood=cal["ood"],
                lugares=[dict(nombre=k, lat=v[0], lon=v[1]) for k, v in LUGARES.items()], version=ds.cfg.get("version", ""), redes=len(ds.members),
                umbrales=dict(rh_alta=R.RH_ALTA, horas_rh=R.HORAS_RH, tmin=R.TMIN_HUTTON, viento_min=R.VIENTO_MIN, viento_max=R.VIENTO_MAX,
                              t_max=R.T_MAX_APLIC, rh_min=R.RH_MIN_APLIC, lluvia_mm=R.LLUVIA_MM, horas_sin_lluvia=R.HORAS_SIN_LLUVIA,
                              hora_ini=R.HORA_INI, hora_fin=R.HORA_FIN))
    json.dump(meta, open(OUT / "meta.json", "w"))

    # ---- demos sin internet: serie GFS oficial (26 h de contexto + 76 h), float32 little-endian ----
    for fecha in ["2024-03-05", "2024-07-10"]:
        Xd, td = R.cargar(fecha)[:2]
        Xd, td = Xd[:R.PASADO + 76], td[:R.PASADO + 76]
        with open(OUT / f"demo_{fecha}.bin", "wb") as fh:
            fh.write(struct.pack("<ii", len(td), 0)); fh.write("".join(td).encode()); fh.write(Xd.astype("<f4").tobytes())
        print("demo", fecha, len(td), "horas desde", td[0])
    print("listo:", sorted(p.name for p in OUT.iterdir()))
