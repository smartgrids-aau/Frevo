/*
 * FREVO charts: a line chart and a strip chart, drawn as SVG.
 *
 *   FrevoCharts.lines(element, {series: [{name, values, low, high, colour, faint}], xLabel, yLabel})
 *   FrevoCharts.strip(element, {rows: [{name, values, mean, colour}], onPick})
 *
 * Series colours come from the CSS variables --series-1 .. --series-8, so a
 * series keeps its colour wherever it appears and both themes are covered.
 * Every chart answers the mouse: the line chart with a crosshair and the
 * values at that generation, the strip chart with the value of a dot.
 */
const FrevoCharts = (() => {
  const NS = "http://www.w3.org/2000/svg";
  const SERIES = 8;

  function el(name, attributes = {}, parent) {
    const node = document.createElementNS(NS, name);
    for (const [key, value] of Object.entries(attributes)) node.setAttribute(key, value);
    if (parent) parent.appendChild(node);
    return node;
  }

  function colour(index) {
    return `var(--series-${(index % SERIES) + 1})`;
  }

  /** Round tick values covering low..high. */
  function ticks(low, high, about) {
    if (!(high > low)) high = low + (low === 0 ? 1 : Math.abs(low) * 0.1);
    const raw = (high - low) / about, magnitude = Math.pow(10, Math.floor(Math.log10(raw)));
    const ratio = raw / magnitude;
    const step = magnitude * (ratio < 1.5 ? 1 : ratio < 3.5 ? 2 : ratio < 7.5 ? 5 : 10);
    const values = [];
    for (let v = Math.floor(low / step) * step; v <= high + step * 1e-9; v += step)
      if (v >= low - step * 1e-9) values.push(Math.abs(v) < step * 1e-9 ? 0 : v);
    const decimals = Math.max(0, Math.min(8, Math.ceil(-Math.log10(step) - 1e-9)));
    return { values, format: v => v.toLocaleString("en-US", { minimumFractionDigits: decimals, maximumFractionDigits: decimals }) };
  }

  function number(v) {
    if (v === null || v === undefined || Number.isNaN(v)) return "–";
    const a = Math.abs(v);
    if (a !== 0 && (a >= 1e5 || a < 1e-3)) return v.toExponential(2);
    return String(Number(v.toPrecision(4)));
  }

  function tooltipFor(host) {
    let tip = host.querySelector(".chart-tip");
    if (!tip) {
      tip = document.createElement("div");
      tip.className = "chart-tip";
      host.appendChild(tip);
    }
    return tip;
  }

  function legend(host, series) {
    const box = document.createElement("div");
    box.className = "chart-legend";
    for (const s of series) {
      if (s.faint) continue;
      const item = document.createElement("span");
      item.innerHTML = `<i style="background:${s.colour}"></i>`;
      item.appendChild(document.createTextNode(s.name));
      box.appendChild(item);
    }
    host.appendChild(box);
  }

  /**
   * Lines over generations. A series may carry a band (low/high arrays).
   * Faint series are drawn thin and without legend entry: single runs behind
   * a mean, for instance.
   */
  function lines(host, options) {
    host.innerHTML = "";
    host.classList.add("chart");
    const series = options.series.map((s, i) => ({ colour: colour(s.colourIndex ?? i), ...s }));
    const named = series.filter(s => !s.faint);
    if (named.length > 1) legend(host, series);

    // Drawn at the real width of its place on the page, so text keeps its size.
    const width = Math.max(420, Math.round(host.clientWidth) || 760);
    const height = options.height || 300, left = 58, right = 16, top = 10, bottom = 36;
    const plotW = width - left - right, plotH = height - top - bottom;
    const svg = el("svg", { viewBox: `0 0 ${width} ${height}`, role: "img" }, host);
    let length = 1, low = Infinity, high = -Infinity;
    for (const s of series) {
      length = Math.max(length, s.values.length);
      for (let i = 0; i < s.values.length; i++) {
        const lo = s.low ? s.low[i] : s.values[i], hi = s.high ? s.high[i] : s.values[i];
        if (Number.isFinite(lo)) low = Math.min(low, lo);
        if (Number.isFinite(hi)) high = Math.max(high, hi);
      }
    }
    if (!Number.isFinite(low)) { low = 0; high = 1; }
    const yTicks = ticks(low, high, 5);
    low = Math.min(low, yTicks.values[0]);
    high = Math.max(high, yTicks.values[yTicks.values.length - 1]);
    const last = Math.max(1, (options.length || length) - 1);
    const x = i => left + (i / last) * plotW;
    const y = v => top + plotH - ((v - low) / (high - low)) * plotH;

    for (const t of yTicks.values) {
      el("line", { class: "grid", x1: left, x2: left + plotW, y1: y(t), y2: y(t) }, svg);
      el("text", { class: "tick", x: left - 8, y: y(t) + 4, "text-anchor": "end" }, svg).textContent = yTicks.format(t);
    }
    const xTicks = ticks(0, last, 6);
    for (const t of xTicks.values) {
      if (t > last) continue;
      el("text", { class: "tick", x: x(t), y: top + plotH + 18, "text-anchor": "middle" }, svg).textContent = xTicks.format(t);
    }
    el("line", { class: "axis", x1: left, x2: left + plotW, y1: top + plotH, y2: top + plotH }, svg);
    el("text", { class: "label", x: left + plotW / 2, y: height - 4, "text-anchor": "middle" }, svg).textContent =
      options.xLabel || "generation";

    for (const s of series) {
      if (s.low && s.high && s.values.length > 1) {
        let d = "";
        for (let i = 0; i < s.values.length; i++) d += `${i ? "L" : "M"}${x(i).toFixed(1)},${y(s.high[i]).toFixed(1)}`;
        for (let i = s.values.length - 1; i >= 0; i--) d += `L${x(i).toFixed(1)},${y(s.low[i]).toFixed(1)}`;
        el("path", { d: d + "Z", fill: s.colour, "fill-opacity": 0.1 }, svg);
      }
    }
    for (const s of series) {
      let d = "";
      for (let i = 0; i < s.values.length; i++)
        if (Number.isFinite(s.values[i])) d += `${d ? "L" : "M"}${x(i).toFixed(1)},${y(s.values[i]).toFixed(1)}`;
      el("path", {
        d, fill: "none", stroke: s.colour, "stroke-width": s.faint ? 1 : 2, "stroke-opacity": s.faint ? 0.45 : 1,
        "stroke-linejoin": "round", "stroke-linecap": "round"
      }, svg);
      if (!s.faint && s.values.length === 1)
        el("circle", { cx: x(0), cy: y(s.values[0]), r: 4, fill: s.colour }, svg);
    }

    // Hover: a crosshair and the values of the named series at that generation.
    const cross = el("line", { class: "crosshair", y1: top, y2: top + plotH, visibility: "hidden" }, svg);
    const dots = named.map(s => el("circle", { r: 4, fill: s.colour, class: "hover-dot", visibility: "hidden" }, svg));
    const tip = tooltipFor(host);
    const hit = el("rect", { x: left, y: top, width: plotW, height: plotH, fill: "transparent" }, svg);
    hit.addEventListener("mousemove", event => {
      const box = svg.getBoundingClientRect();
      const px = ((event.clientX - box.left) / box.width) * width;
      const i = Math.max(0, Math.min(last, Math.round(((px - left) / plotW) * last)));
      cross.setAttribute("x1", x(i));
      cross.setAttribute("x2", x(i));
      cross.setAttribute("visibility", "visible");
      let html = `<b>${options.xLabel || "generation"} ${i}</b>`;
      named.forEach((s, k) => {
        const v = s.values[Math.min(i, s.values.length - 1)];
        const shown = i < s.values.length || options.holdLast;
        dots[k].setAttribute("visibility", shown && Number.isFinite(v) ? "visible" : "hidden");
        if (shown && Number.isFinite(v)) {
          dots[k].setAttribute("cx", x(Math.min(i, s.values.length - 1)));
          dots[k].setAttribute("cy", y(v));
          html += `<div><i style="background:${s.colour}"></i>${s.name}<span>${number(v)}</span></div>`;
        }
      });
      tip.innerHTML = html;
      tip.style.display = "block";
      const hostBox = host.getBoundingClientRect();
      const tx = event.clientX - hostBox.left + 14;
      tip.style.left = (tx + tip.offsetWidth > hostBox.width ? tx - tip.offsetWidth - 28 : tx) + "px";
      tip.style.top = (event.clientY - hostBox.top + 10) + "px";
    });
    hit.addEventListener("mouseleave", () => {
      cross.setAttribute("visibility", "hidden");
      dots.forEach(d => d.setAttribute("visibility", "hidden"));
      tip.style.display = "none";
    });
  }

  /**
   * One row per group, one dot per value, a bar at the mean. Equal values are
   * stacked so that every run stays visible. onPick(row, index) is called when
   * a dot is clicked.
   */
  function strip(host, options) {
    host.innerHTML = "";
    host.classList.add("chart");
    const rows = options.rows.map((r, i) => ({ colour: colour(r.colourIndex ?? i), ...r }));
    const rowH = 44, names = 190, width = Math.max(420, Math.round(host.clientWidth) || 760), top = 8, bottom = 30, right = 24;
    const height = top + rows.length * rowH + bottom, plotW = width - names - right;
    const svg = el("svg", { viewBox: `0 0 ${width} ${height}`, role: "img" }, host);
    let low = Infinity, high = -Infinity;
    for (const r of rows) for (const v of r.values) { low = Math.min(low, v); high = Math.max(high, v); }
    if (high === low) { // every run ended with the same value: put it in the middle
      const margin = Math.abs(low) * 0.05 || 0.05;
      low -= margin;
      high += margin;
    }
    const xTicks = ticks(low, high, 6);
    low = Math.min(low, xTicks.values[0]);
    high = Math.max(high, xTicks.values[xTicks.values.length - 1]);
    const x = v => names + ((v - low) / (high - low)) * plotW;
    for (const t of xTicks.values) {
      el("line", { class: "grid", x1: x(t), x2: x(t), y1: top, y2: top + rows.length * rowH }, svg);
      el("text", { class: "tick", x: x(t), y: top + rows.length * rowH + 18, "text-anchor": "middle" }, svg).textContent =
        xTicks.format(t);
    }
    const tip = tooltipFor(host);
    rows.forEach((row, r) => {
      const cy = top + r * rowH + rowH / 2;
      const label = el("text", { class: "label", x: names - 14, y: cy + 4, "text-anchor": "end" }, svg);
      label.textContent = row.name.length > 26 ? row.name.slice(0, 25) + "…" : row.name;
      if (Number.isFinite(row.mean))
        el("line", { class: "mean", x1: x(row.mean), x2: x(row.mean), y1: cy - 13, y2: cy + 13 }, svg);
      const placed = [];
      row.values.forEach((v, i) => {
        let dy = 0;
        for (let level = 0; level < 9; level++) {
          dy = Math.floor((level + 1) / 2) * 5.5 * (level % 2 === 0 ? 1 : -1);
          if (placed.every(p => Math.hypot(p[0] - x(v), p[1] - dy) >= 7)) break;
        }
        placed.push([x(v), dy]);
        const dot = el("circle", { cx: x(v), cy: cy + dy, r: 4.5, fill: row.colour, class: "dot" + (options.onPick ? " pick" : "") }, svg);
        dot.addEventListener("mouseenter", event => {
          tip.innerHTML = `<b>${row.name}</b><div>run ${i}<span>${number(v)}</span></div>` +
            (options.onPick ? "<div class='hint'>click to open this run</div>" : "");
          tip.style.display = "block";
          const hostBox = host.getBoundingClientRect();
          tip.style.left = Math.min(hostBox.width - tip.offsetWidth - 4, event.clientX - hostBox.left + 12) + "px";
          tip.style.top = (event.clientY - hostBox.top + 12) + "px";
        });
        dot.addEventListener("mouseleave", () => { tip.style.display = "none"; });
        if (options.onPick) dot.addEventListener("click", () => options.onPick(row, i));
      });
    });
  }

  return { lines, strip, number, colour };
})();
