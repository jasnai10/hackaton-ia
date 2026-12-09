// Rancha Alerta 3 km · interfaz (mapa primero)
(() => {
  "use strict";
  const $ = (id) => document.getElementById(id);
  const q = new URLSearchParams(location.search);
  const S = {
    lat: q.has("lat") ? parseFloat(q.get("lat")) : null,
    lon: q.has("lon") ? parseFloat(q.get("lon")) : null,
    demo: q.get("demo") || null,
    capa: q.get("capa") || "rancha",
    fuente: "modelo",
    k: 0,
  };
  let meta = null, overlay = null, marca = null, limites = null, tMapa = null, pedidoMapa = 0, pedidoPron = 0;

  const map = L.map("map", { zoomControl: false, attributionControl: true });
  L.control.zoom({ position: "bottomright" }).addTo(map);
  L.tileLayer("https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png", {
    maxZoom: 13, attribution: "© OpenStreetMap",
  }).addTo(map);
  map.setView([-9.33, -77.57], 9);

  function toast(msg) {
    const t = $("toast"); t.textContent = msg; t.classList.remove("oculto");
    clearTimeout(toast._t); toast._t = setTimeout(() => t.classList.add("oculto"), 3500);
  }
  function el(tag, txt, cls) { const e = document.createElement(tag); if (txt != null) e.textContent = txt; if (cls) e.className = cls; return e; }
  function demoParam() { return S.demo ? "&demo=" + encodeURIComponent(S.demo) : ""; }
  function urlEstado() {
    const p = new URLSearchParams();
    if (S.lat != null) { p.set("lat", S.lat.toFixed(3)); p.set("lon", S.lon.toFixed(3)); }
    if (S.demo) p.set("demo", S.demo);
    if (S.capa !== "rancha") p.set("capa", S.capa);
    history.replaceState(null, "", "?" + p.toString());
  }
  async function api(path) {
    const r = await fetch(path);
    let j = null; try { j = await r.json(); } catch (e) { /* sin cuerpo */ }
    if (!r.ok) throw new Error((j && j.detail) || ("Error " + r.status));
    return j;
  }
  function dentro(lat, lon) {
    return limites && lat >= limites[0][0] - 0.02 && lat <= limites[1][0] + 0.02 && lon >= limites[0][1] - 0.02 && lon <= limites[1][1] + 0.02;
  }

  // ---------------- Mapa ----------------
  async function cargarMapa() {
    const id = ++pedidoMapa;
    try {
      const m = await api(`/api/mapa?capa=${S.capa}&fuente=${S.fuente}&k=${S.k}${demoParam()}`);
      if (id !== pedidoMapa) return;                       // llegó una respuesta más nueva
      const img = "data:image/png;base64," + m.png;
      if (overlay) { overlay.setUrl(img); overlay.setBounds(L.latLngBounds(m.bounds)); }
      else overlay = L.imageOverlay(img, m.bounds, { opacity: 1, interactive: false }).addTo(map);
      $("k").max = Math.max(0, Math.min(71, m.horas - 1));
      $("hora").textContent = m.hora;
      $("ley-tit").textContent = (S.fuente === "dif" ? "Modelo − GFS · " : "") + m.titulo + " (" + m.unidad + ")";
      $("ley-img").src = "data:image/png;base64," + m.leyenda;
      $("ley-min").textContent = m.vmin; $("ley-max").textContent = m.vmax;
      $("leyenda").classList.remove("oculto");
      $("aviso").classList.add("oculto");
    } catch (e) {
      if (id === pedidoMapa) mostrarAviso(e.message);
    }
  }
  function mapaPronto() { clearTimeout(tMapa); tMapa = setTimeout(cargarMapa, 150); }

  function mostrarAviso(msg) {
    const a = $("aviso"); a.textContent = msg;
    if (!S.demo) {
      const b = el("button", "Usar demo 2024"); b.onclick = () => { $("demo").checked = true; cambiarDemo(); }; a.appendChild(b);
    }
    a.classList.remove("oculto");
  }

  // ---------------- Pronóstico de la chacra ----------------
  async function cargarPronostico() {
    if (S.lat == null) return;
    const id = ++pedidoPron;
    $("panel").classList.add("cargando");
    try {
      const p = await api(`/api/pronostico?lat=${S.lat}&lon=${S.lon}${demoParam()}`);
      if (id !== pedidoPron) return;
      pintar(p);
      $("aviso").classList.add("oculto");
    } catch (e) {
      if (id === pedidoPron) mostrarAviso(e.message);
    } finally {
      if (id === pedidoPron) $("panel").classList.remove("cargando");
    }
  }

  function pintar(p) {
    $("vacio").classList.add("oculto"); $("contenido").classList.remove("oculto");
    const a = $("alerta"); a.className = p.nivel;
    $("cabecera").textContent = p.cabecera; $("mensaje").textContent = p.mensaje;

    const d = $("dias"); d.replaceChildren();
    p.dias.forEach((x) => {
      const c = el("div", null, "dia " + x.nivel); c.title = x.texto;
      c.append(el("b", x.dia), el("span", x.nivel.toUpperCase()), el("div", `${x.horas_rh90} h húmedas · mín ${x.tmin}°`));
      d.appendChild(c);
    });
    if (!p.dias.length) d.appendChild(el("p", "Horizonte muy corto para evaluar días completos.", "nota"));

    const v = $("ventanas"); v.replaceChildren();
    p.ventanas.forEach((x) => v.appendChild(el("li", x.texto + (x.confiable ? " ✓" : " · viento cerca del límite: verifica en campo"))));
    if (!p.ventanas.length) v.appendChild(el("li", "No hay horas con viento suave, sin lluvia y temperatura y humedad adecuadas."));
    $("sinlluvia").classList.toggle("oculto", p.lluvia);

    const c = $("conf"); c.replaceChildren();
    c.append(el("b", `Confianza ${p.confianza} · celda ${p.celda[0]},${p.celda[1]} · ${p.altitud.toLocaleString("es-PE")} m`), el("br"),
      el("span", `Error típico esperado: ±${p.error.T} °C, ±${p.error.RH} % de humedad, ±${p.error.viento} km/h de viento (medido fuera de muestra).`));
    if (p.fuera_de_lo_conocido > 0.3) {
      c.append(el("br"), el("b", `Atención: el clima de estos días se aleja de lo que vio el modelo al entrenar (${Math.round(100 * p.fuera_de_lo_conocido)} % de las horas). Más incertidumbre.`));
    }

    const t = $("comp"); t.replaceChildren();
    const fila = (cells, th) => { const r = el("tr"); cells.forEach((x) => r.appendChild(el(th ? "th" : "td", x))); t.appendChild(r); };
    fila(["", "Modelo 3 km", "GFS 27 km"], true);
    fila(["Temperatura mínima", p.comparacion.tmin_modelo + " °C", p.comparacion.tmin_gfs + " °C"]);
    fila(["Horas con humedad ≥ 90 %", p.comparacion.rh90_modelo, p.comparacion.rh90_gfs]);
    fila(["Viento medio", p.comparacion.viento_modelo + " km/h", p.comparacion.viento_gfs + " km/h"]);

    const h = $("horas"); h.replaceChildren();
    const cab = el("tr"); ["Hora", "T °C", "Hum. %", "Viento", "Lluvia"].forEach((x) => cab.appendChild(el("th", x))); h.appendChild(cab);
    p.horas.forEach((x) => {
      const r = el("tr");
      [x.h, x.T, x.RH, x.v, x.ll == null ? "—" : x.ll].forEach((y) => r.appendChild(el("td", String(y))));
      h.appendChild(r);
    });
  }

  // ---------------- Ubicación ----------------
  function ponerChacra(lat, lon, centrar) {
    if (!dentro(lat, lon)) { toast("Esa ubicación está fuera de la zona del modelo"); return; }
    S.lat = lat; S.lon = lon;
    if (marca) marca.setLatLng([lat, lon]);
    else marca = L.circleMarker([lat, lon], { radius: 9, color: "#fff", weight: 3, fillColor: "#26215C", fillOpacity: 1 }).addTo(map);
    if (centrar) map.panTo([lat, lon]);
    urlEstado(); cargarPronostico();
    if (window.innerWidth < 900) $("panel").classList.remove("plegado");
  }
  map.on("click", (e) => { $("lugar").value = ""; ponerChacra(e.latlng.lat, e.latlng.lng, false); });
  $("lugar").onchange = (e) => {
    const v = meta && meta.lugares[e.target.value]; if (v) ponerChacra(v[0], v[1], true);
  };
  $("gps").onclick = () => {
    if (!navigator.geolocation) { toast("Tu navegador no da la ubicación"); return; }
    navigator.geolocation.getCurrentPosition(
      (pos) => ponerChacra(pos.coords.latitude, pos.coords.longitude, true),
      () => toast("No se pudo obtener tu ubicación"), { timeout: 10000 });
  };

  // ---------------- Controles ----------------
  document.querySelectorAll("[data-capa]").forEach((b) => b.onclick = () => {
    S.capa = b.dataset.capa; document.querySelectorAll("[data-capa]").forEach((x) => x.classList.toggle("on", x === b)); urlEstado(); mapaPronto();
  });
  document.querySelectorAll("[data-fuente]").forEach((b) => b.onclick = () => {
    S.fuente = b.dataset.fuente; document.querySelectorAll("[data-fuente]").forEach((x) => x.classList.toggle("on", x === b)); mapaPronto();
  });
  $("k").oninput = (e) => { S.k = parseInt(e.target.value, 10) || 0; mapaPronto(); };
  $("asa").onclick = () => $("panel").classList.toggle("expandido");

  function cambiarDemo() {
    S.demo = $("demo").checked ? ($("fecha").value || "2024-03-05") : null;
    $("fecha").disabled = !$("demo").checked;
    S.k = 0; $("k").value = 0; urlEstado(); cargarMapa(); cargarPronostico();
  }
  $("demo").onchange = cambiarDemo;
  $("fecha").onchange = () => { if ($("demo").checked) cambiarDemo(); };

  // ---------------- Inicio ----------------
  (async () => {
    try {
      meta = await api("/api/meta");
    } catch (e) { mostrarAviso("No se pudo conectar con el servidor de la app."); return; }
    limites = meta.limites;
    L.rectangle(limites, { color: "#0F6E56", weight: 1.5, fill: false, dashArray: "4 4", interactive: false }).addTo(map);
    const movil = window.innerWidth < 900;
    map.fitBounds(limites, { paddingTopLeft: [10, 170], paddingBottomRight: [10, movil ? Math.round(window.innerHeight * 0.38) + 10 : 10] });
    Object.keys(meta.lugares).forEach((n) => { const o = el("option", n); o.value = n; $("lugar").appendChild(o); });
    $("version").textContent = `Modelo ${meta.version} · ${meta.redes} redes cargadas en la app.`;
    document.querySelectorAll("[data-capa]").forEach((x) => x.classList.toggle("on", x.dataset.capa === S.capa));
    if (S.demo) { $("demo").checked = true; $("fecha").disabled = false; $("fecha").value = S.demo; }
    cargarMapa();
    if (S.lat != null && !isNaN(S.lat) && !isNaN(S.lon)) ponerChacra(S.lat, S.lon, true);
  })();
  window.addEventListener("resize", () => map.invalidateSize());
})();
