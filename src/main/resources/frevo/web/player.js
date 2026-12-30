/*
 * FREVO replay player: draws the scenes a problem recorded onto a canvas.
 *
 *   FrevoPlayer.mount(element, replay)   // replay = Results.describe(Replay) as JSON
 *
 * A scene is {view: [left, top, right, bottom], caption, shapes}, a shape is
 * ["c", x, y, radius, colour] | ["r", x, y, width, height, colour] |
 * ["l", x1, y1, x2, y2, width, colour] | ["p", [x, y, ...], colour] |
 * ["t", x, y, size, text, colour].
 */
const FrevoPlayer = (() => {

  function draw(canvas, scene) {
    const ctx = canvas.getContext("2d");
    const [left, top, right, bottom] = scene.view;
    const scale = Math.min(canvas.width / (right - left), canvas.height / (bottom - top));
    const offsetX = (canvas.width - scale * (right - left)) / 2;
    const offsetY = (canvas.height - scale * (bottom - top)) / 2;
    ctx.setTransform(1, 0, 0, 1, 0, 0);
    ctx.clearRect(0, 0, canvas.width, canvas.height);
    ctx.setTransform(scale, 0, 0, scale, offsetX - left * scale, offsetY - top * scale);
    for (const s of scene.shapes) {
      const colour = s[s.length - 1];
      ctx.fillStyle = colour;
      ctx.strokeStyle = colour;
      switch (s[0]) {
        case "c":
          ctx.beginPath();
          ctx.arc(s[1], s[2], s[3], 0, 2 * Math.PI);
          ctx.fill();
          break;
        case "r":
          ctx.fillRect(s[1], s[2], s[3], s[4]);
          break;
        case "l":
          ctx.lineWidth = s[5];
          ctx.lineCap = "round";
          ctx.beginPath();
          ctx.moveTo(s[1], s[2]);
          ctx.lineTo(s[3], s[4]);
          ctx.stroke();
          break;
        case "p":
          ctx.beginPath();
          for (let i = 0; i < s[1].length; i += 2) ctx.lineTo(s[1][i], s[1][i + 1]);
          ctx.closePath();
          ctx.fill();
          break;
        case "t":
          ctx.font = s[3] + "px system-ui, sans-serif";
          ctx.textAlign = "center";
          ctx.textBaseline = "middle";
          ctx.fillText(s[4], s[1], s[2]);
          break;
      }
    }
  }

  function mount(element, replay, options = {}) {
    const frames = replay.frames || [];
    element.innerHTML = "";
    const canvas = document.createElement("canvas");
    const ratio = window.devicePixelRatio || 1;
    const width = options.width || 720, height = options.height || 480;
    canvas.width = width * ratio;
    canvas.height = height * ratio;
    canvas.style.width = width + "px";
    canvas.style.maxWidth = "100%";
    element.appendChild(canvas);

    const bar = document.createElement("div");
    bar.className = "bar";
    const play = document.createElement("button");
    const slider = document.createElement("input");
    slider.type = "range";
    slider.min = 0;
    slider.max = Math.max(0, frames.length - 1);
    slider.value = 0;
    slider.style.flex = "1";
    const speed = document.createElement("select");
    for (const factor of [0.25, 0.5, 1, 2, 4, 8]) {
      const option = document.createElement("option");
      option.value = factor;
      option.textContent = factor + "x";
      if (factor === 1) option.selected = true;
      speed.appendChild(option);
    }
    bar.append(play, slider, speed);
    element.appendChild(bar);
    const caption = document.createElement("div");
    caption.className = "caption";
    element.appendChild(caption);
    const summary = document.createElement("div");
    summary.className = "summary";
    const notes = Object.entries(replay.notes || {}).map(([k, v]) => k + ": " + v).join("   ");
    summary.textContent = "score: " + (replay.scores || []).map(v => Number(v).toPrecision(5)).join(" / ")
      + (notes ? "   " + notes : "");
    element.appendChild(summary);

    if (frames.length === 0) {
      caption.textContent = "This problem records no pictures.";
      play.disabled = true;
      return { stop() {} };
    }

    let index = 0, timer = null;
    function show(i) {
      index = Math.max(0, Math.min(frames.length - 1, i));
      slider.value = index;
      draw(canvas, frames[index]);
      caption.textContent = frames[index].caption || "";
    }
    function stop() {
      if (timer) clearInterval(timer);
      timer = null;
      play.textContent = "Play";
    }
    function start() {
      if (index >= frames.length - 1) index = -1;
      play.textContent = "Pause";
      timer = setInterval(() => {
        if (index >= frames.length - 1) stop(); else show(index + 1);
      }, 1000 / ((replay.framesPerSecond || 25) * Number(speed.value)));
    }
    play.onclick = () => timer ? stop() : start();
    slider.oninput = () => { stop(); show(Number(slider.value)); };
    speed.onchange = () => { if (timer) { stop(); start(); } };
    show(options.frame || 0);
    if (options.autoplay !== false && !options.frame) start();
    return { stop, show };
  }

  return { mount, draw };
})();
