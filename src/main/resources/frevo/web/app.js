/*
 * FREVO workbench. Four views, chosen by the address after the #:
 *
 *   #/new              put an experiment together and start it
 *   #/runs, #/runs/3   experiments started from here, with live progress
 *   #/results[/name]   stored results: comparison, charts, replays
 *   #/components       the catalogue as a reference
 */
"use strict";

const main = document.getElementById("main");
const KINDS = ["problem", "representation", "method", "ranking"];
let catalogue = null;       // {problem: [...], representation: [...], ...}
let examples = [];
let refresh = null;         // timer of the current view
const openSettings = new Set(); // components whose settings the user unfolded

// ------------------------------------------------------------------ helpers

async function api(path, body) {
  const response = await fetch("/api/" + path, body === undefined ? {} : {
    method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify(body)
  });
  const data = await response.json();
  if (!response.ok) throw new Error(data.error || response.statusText);
  return data;
}

function h(tag, attributes = {}, ...children) {
  const node = document.createElement(tag);
  for (const [key, value] of Object.entries(attributes)) {
    if (key.startsWith("on")) node.addEventListener(key.slice(2), value);
    else if (key === "class") node.className = value;
    else if (value === true) node.setAttribute(key, "");
    else if (value !== false && value !== null && value !== undefined) node.setAttribute(key, value);
  }
  for (const child of children.flat(Infinity)) {
    if (child === null || child === undefined || child === false) continue;
    node.appendChild(typeof child === "string" || typeof child === "number" ? document.createTextNode(child) : child);
  }
  return node;
}

/** Replaces the content of a node; like h(), it skips empty children and flattens lists. */
function fill(target, ...children) {
  const nodes = children.flat(Infinity).filter(c => c !== null && c !== undefined && c !== false)
    .map(c => typeof c === "string" || typeof c === "number" ? document.createTextNode(c) : c);
  target.replaceChildren(...nodes);
}

const num = FrevoCharts.number;
const firstSentence = text => { const end = text.indexOf(". "); return end < 0 ? text : text.slice(0, end + 1); };
const find = (kind, name) => catalogue[kind].find(c => c.name.toLowerCase() === String(name).toLowerCase());

function stateBadge(state) {
  return h("span", { class: "state " + state }, state);
}

function showError(error) {
  main.prepend(h("div", { class: "status error" }, String(error.message || error)));
}

// ------------------------------------------------------- experiment builder

/** What the form holds. Settings are kept per component and only where they differ from the default. */
const builder = {
  name: "", problem: "", representation: ["FeedForwardNet"], method: ["GA"], ranking: "",
  settings: {}, runs: "1", seed: "1", compare: { representation: false, method: false },
};

function chosen(kind) {
  if (kind === "problem") return builder.problem ? [builder.problem] : [];
  if (kind === "ranking") return builder.ranking ? [builder.ranking] : [];
  return builder[kind];
}

/** The experiment as text: what the command line would run. */
function builderText() {
  const lines = [];
  if (builder.name) lines.push("name = " + builder.name);
  for (const kind of KINDS) {
    const names = chosen(kind);
    if (names.length === 0) continue;
    lines.push(kind + " = " + names.join(" | "));
    for (const name of names) {
      for (const [setting, value] of Object.entries(builder.settings[name] || {}))
        lines.push((names.length > 1 ? name : kind) + "." + setting + " = " + value);
    }
  }
  if (builder.runs !== "1") lines.push("runs = " + builder.runs);
  if (builder.seed !== "1") lines.push("seed = " + builder.seed);
  return lines.join("\n") + "\n";
}

/** Reads experiment text into the form; unknown lines are reported by the server's check, not here. */
function readText(text) {
  const fresh = { name: "", problem: "", representation: ["FeedForwardNet"], method: ["GA"], ranking: "", settings: {}, runs: "1", seed: "1" };
  const pending = [];
  for (let line of text.split("\n")) {
    line = line.replace(/#.*/, "").trim();
    const equals = line.indexOf("=");
    if (equals < 0) continue;
    const key = line.slice(0, equals).trim(), value = line.slice(equals + 1).trim();
    const lower = key.toLowerCase();
    if (["name", "runs", "seed"].includes(lower)) fresh[lower] = value;
    else if (KINDS.includes(lower)) {
      const names = value.split("|").map(v => v.trim()).filter(Boolean).map(v => (find(lower, v) || { name: v }).name);
      if (lower === "problem" || lower === "ranking") fresh[lower] = names[0] || "";
      else fresh[lower] = names;
    } else if (key.includes(".")) pending.push([key.slice(0, key.indexOf(".")), key.slice(key.indexOf(".") + 1), value]);
  }
  for (const [head, setting, value] of pending) {
    const kind = KINDS.find(k => k === head.toLowerCase());
    const targets = kind ? (kind === "problem" || kind === "ranking" ? [fresh[kind]] : fresh[kind])
      : [(KINDS.map(k => find(k, head)).find(Boolean) || { name: head }).name];
    for (const name of targets.filter(Boolean)) {
      const component = KINDS.map(k => find(k, name)).find(Boolean);
      if (kind && component && !component.parameters.some(p => p.name === setting)) continue;
      (fresh.settings[name] = fresh.settings[name] || {})[setting] = value;
    }
  }
  Object.assign(builder, fresh);
  builder.compare = { representation: builder.representation.length > 1, method: builder.method.length > 1 };
}

function viewNew() {
  const text = h("textarea", { class: "code", spellcheck: "false" });
  const status = h("div", { class: "status" }, "Choose a problem to begin.");
  const start = h("button", { class: "primary", disabled: true }, "Run experiment");
  const steps = h("div");
  let checkTimer = null, lastCheck = null;

  async function check() {
    try {
      lastCheck = await api("check", { text: text.value });
    } catch (error) {
      lastCheck = { ok: false, error: error.message };
    }
    status.className = "status " + (lastCheck.ok ? "ok" : "error");
    start.disabled = !lastCheck.ok;
    if (!lastCheck.ok) { status.textContent = lastCheck.error; return; }
    const variants = lastCheck.variants, possible = variants.filter(v => !v.problem);
    const runs = possible.reduce((sum, v) => sum + v.runs, 0);
    status.textContent = possible.length === 1
      ? `Ready: ${runs} run${runs > 1 ? "s" : ""}. The controller gets ${variants[0].inputs} inputs and gives ${variants[0].outputs} outputs.`
      : `Ready: ${possible.length} variants, ${runs} runs in total.`;
    const skipped = variants.filter(v => v.problem);
    if (skipped.length)
      status.append(h("div", { class: "muted" }, `Will be skipped: ${skipped.map(v => v.label).join(", ")} (${skipped[0].problem}).`));
    start.textContent = possible.length > 1 ? `Run ${possible.length} variants` : "Run experiment";
  }
  const scheduleCheck = () => { clearTimeout(checkTimer); checkTimer = setTimeout(check, 250); };

  function changed() { text.value = builderText(); draw(); scheduleCheck(); }
  text.addEventListener("input", () => { readText(text.value); draw(); scheduleCheck(); });

  function settingsOf(kind, name) {
    const component = find(kind, name);
    if (!component) return h("div", { class: "status error" }, `There is no ${kind} named ${name}.`);
    const values = builder.settings[name] || {};
    const row = p => {
      const current = values[p.name];
      let input;
      const store = value => {
        const own = builder.settings[name] = builder.settings[name] || {};
        if (value === "" || value === p.default) delete own[p.name]; else own[p.name] = value;
        if (Object.keys(own).length === 0) delete builder.settings[name];
        text.value = builderText();
        input.classList.toggle("changed", p.name in (builder.settings[name] || {}));
        scheduleCheck();
      };
      if (p.type === "boolean") {
        input = h("select", { onchange: () => store(input.value) },
          h("option", { value: "true" }, "yes"), h("option", { value: "false" }, "no"));
        input.value = current ?? p.default;
      } else if (p.type === "choice") {
        input = h("select", { onchange: () => store(input.value) }, p.choices.map(c => h("option", { value: c }, c)));
        input.value = current ?? p.default;
      } else {
        const numeric = p.type === "int" || p.type === "long" || p.type === "double";
        // A plain text box: a setting may also list alternatives, e.g. "20 | 50 | 100".
        input = h("input", {
          type: "text", inputmode: numeric ? "decimal" : "text", placeholder: p.shown, value: current ?? "",
          title: numeric && (p.min !== null || p.max !== null) ? `allowed: ${p.min ?? "…"} to ${p.max ?? "…"}` : "",
          oninput: () => {
            const invalid = numeric && input.value.split("|").some(part => part.trim() !== "" &&
              (Number.isNaN(Number(part)) || (p.min !== null && Number(part) < p.min) || (p.max !== null && Number(part) > p.max)));
            input.classList.toggle("invalid", invalid);
            store(input.value.trim());
          }
        });
      }
      input.classList.toggle("changed", current !== undefined);
      return h("div", { class: "setting" }, h("label", {}, p.name), input, h("div", { class: "doc" }, p.doc));
    };
    const rows = component.parameters.filter(p => !p.fine).map(row), fine = component.parameters.filter(p => p.fine);
    const changedCount = Object.keys(values).length;
    return h("div", { class: "settings" }, h("div", { class: "about" }, h("b", {}, component.name + ". "), component.doc),
      rows.length === 0 ? null : h("details", { open: kind === "problem" || changedCount > 0 || openSettings.has(name),
        ontoggle: event => { if (event.target.open) openSettings.add(name); else openSettings.delete(name); } },
        h("summary", {}, `Settings of ${component.name} (${rows.length})`), rows,
        fine.length === 0 ? null : h("details", { class: "fine", open: fine.some(p => p.name in values) || openSettings.has(name + " fine"),
          ontoggle: event => { event.stopPropagation(); if (event.target.open) openSettings.add(name + " fine"); else openSettings.delete(name + " fine"); } },
          h("summary", {}, `Fine tuning (${fine.length}) – the defaults were measured; rarely worth changing`), fine.map(row))));
  }

  function fits(kind, component) {
    const problem = find("problem", builder.problem);
    if (!problem) return true;
    const roles = problem.roles.length > 0;
    if (kind === "method") return (component.name === "Coevolution") === roles;
    if (kind === "ranking") return roles ? false : problem.game ? component.name !== "Absolute" : component.name === "Absolute";
    return true;
  }

  function section(number, kind, title, hint) {
    const many = kind === "representation" || kind === "method";
    const selected = chosen(kind);
    const cards = catalogue[kind].map(component => h("button", {
      class: "card" + (selected.includes(component.name) ? " selected" : "") + (fits(kind, component) ? "" : " unfit"),
      title: fits(kind, component) ? "" : "Does not fit the chosen problem",
      onclick: () => {
        if (!many) builder[kind] = builder[kind] === component.name && kind === "ranking" ? "" : component.name;
        else if (builder.compare[kind]) {
          const list = builder[kind].includes(component.name) ? builder[kind].filter(n => n !== component.name)
            : [...builder[kind], component.name];
          if (list.length) builder[kind] = list;
        } else builder[kind] = [component.name];
        if (kind === "problem") adaptToProblem();
        changed();
      }
    }, h("b", {}, component.name), h("span", {}, firstSentence(component.doc))));
    const compare = many ? h("label", { class: "toggle" }, h("input", {
      type: "checkbox", checked: builder.compare[kind], onchange: event => {
        builder.compare[kind] = event.target.checked;
        if (!event.target.checked) builder[kind] = builder[kind].slice(0, 1);
        changed();
      }
    }), "compare several") : null;
    return h("div", { class: "panel" },
      h("div", { class: "step" }, h("span", { class: "number" }, number), h("h2", {}, title), compare,
        h("span", { class: "hint" }, hint)),
      h("div", { class: "cards" }, cards), selected.map(name => settingsOf(kind, name)));
  }

  /** After a change of problem: switch to a method that can handle it, forget a ranking that cannot. */
  function adaptToProblem() {
    const problem = find("problem", builder.problem);
    if (!problem) return;
    const roles = problem.roles.length > 0;
    if (roles) builder.method = ["Coevolution"];
    else if (builder.method.includes("Coevolution")) builder.method = ["GA"];
    builder.compare.method = builder.method.length > 1;
    if (builder.ranking && !fits("ranking", find("ranking", builder.ranking))) builder.ranking = "";
  }

  function draw() {
    const problem = find("problem", builder.problem);
    const automatic = !problem ? "" : problem.roles.length ? "not needed: the co-evolution method arranges the games"
      : problem.game ? "automatic: SwissTournament" : "automatic: Absolute";
    fill(steps, 
      section(1, "problem", "Problem", "the task and its score"),
      section(2, "representation", "Representation", "the kind of controller to evolve"),
      section(3, "method", "Method", "how the search works"),
      h("div", { class: "panel" },
        h("div", { class: "step" }, h("span", { class: "number" }, 4), h("h2", {}, "Runs"),
          h("span", { class: "hint" }, "evolution is random: judge a setting by several runs")),
        h("div", { class: "setting" }, h("label", {}, "runs"),
          h("input", { type: "number", min: 1, value: builder.runs, oninput: e => { builder.runs = e.target.value || "1"; text.value = builderText(); scheduleCheck(); } }),
          h("div", { class: "doc" }, "Independent repetitions. Run i uses seed + i.")),
        h("div", { class: "setting" }, h("label", {}, "seed"),
          h("input", { type: "number", value: builder.seed, oninput: e => { builder.seed = e.target.value || "1"; text.value = builderText(); scheduleCheck(); } }),
          h("div", { class: "doc" }, "The same seed gives exactly the same run again.")),
        h("div", { class: "setting" }, h("label", {}, "name"),
          h("input", { type: "text", value: builder.name, placeholder: builder.problem || "experiment", oninput: e => { builder.name = e.target.value.trim(); text.value = builderText(); } }),
          h("div", { class: "doc" }, "Results are stored under this name.")),
        h("details", { open: builder.ranking !== "" },
          h("summary", {}, "Ranking — " + (builder.ranking || automatic)),
          problem && problem.roles.length ? null : [h("div", { class: "cards" }, catalogue.ranking.map(c => h("button", {
            class: "card" + (builder.ranking === c.name ? " selected" : "") + (fits("ranking", c) ? "" : " unfit"),
            onclick: () => { builder.ranking = builder.ranking === c.name ? "" : c.name; changed(); }
          }, h("b", {}, c.name), h("span", {}, firstSentence(c.doc))))),
          builder.ranking ? settingsOf("ranking", builder.ranking) : null])));
  }

  start.addEventListener("click", async () => {
    start.disabled = true;
    try {
      const job = await api("jobs", { text: text.value, name: builder.name || builder.problem });
      location.hash = "#/runs/" + job.id;
    } catch (error) {
      status.className = "status error";
      status.textContent = error.message;
      start.disabled = false;
    }
  });

  const picker = h("select", {
    onchange: () => {
      const example = examples.find(e => e.name === picker.value);
      if (example) { readText(example.text); builder.name = example.name.split("/").pop(); text.value = builderText(); draw(); scheduleCheck(); }
      picker.value = "";
    }
  }, h("option", { value: "" }, "Start from an example …"),
    examples.map(e => h("option", { value: e.name, title: e.summary }, e.name + " — " + e.summary.slice(0, 60))));

  fill(main, 
    h("h1", {}, "New experiment"),
    h("p", { class: "lead" }, "Pick a task, the kind of controller to evolve for it, and a search method. " +
      "Tick “compare several” to run alternatives side by side."),
    h("div", { class: "columns" }, steps,
      h("div", { class: "sticky" }, h("div", { class: "panel" },
        h("div", { class: "row" }, h("h2", {}, "Your experiment"), h("span", { class: "spacer" }), picker),
        text, status, h("div", { class: "row" }, start,
          h("span", { class: "muted" }, "This text is the experiment. You can edit it here, or save it as a .frevo file and run it from the command line."))))));
  text.value = builderText();
  draw();
  if (builder.problem) check();
}

// --------------------------------------------------------------------- runs

async function viewRuns() {
  const jobs = await api("jobs");
  fill(main, h("h1", {}, "Runs"),
    h("p", { class: "lead" }, "Experiments started from this workbench. They run one after the other; each uses all processors."),
    jobs.length === 0 ? h("div", { class: "panel empty" }, "Nothing has been started yet. ", h("a", { href: "#/new" }, "Set up an experiment"), ".")
      : h("div", { class: "panel" }, h("table", {},
        h("tr", {}, h("th", {}, "experiment"), h("th", {}, "state"), h("th", {}, "progress"), h("th", { class: "num" }, "runs")),
        jobs.map(job => h("tr", { class: "clickable", onclick: () => { location.hash = "#/runs/" + job.id; } },
          h("td", {}, h("b", {}, job.name)), h("td", {}, stateBadge(job.state)),
          h("td", {}, h("div", { class: "progress" }, h("i", { style: `width:${Math.round(job.progress * 100)}%` }))),
          h("td", { class: "num" }, `${job.runsFinished} / ${job.runsTotal}`))))));
  if (jobs.some(j => ["running", "queued", "paused"].includes(j.state))) refresh = setTimeout(route, 1500);
}

async function viewRun(id) {
  const chart = h("div"), table = h("div"), head = h("div"), replay = h("div", { class: "replay" });
  const watch = h("button", {}, "Watch the current champion");
  let seed = 1;
  watch.addEventListener("click", async () => {
    try {
      const data = await api(`jobs/${id}/replay?seed=${seed++}`);
      FrevoPlayer.mount(replay, data);
    } catch (error) {
      fill(replay, h("div", { class: "status note" }, error.message));
    }
  });
  fill(main, head, h("div", { class: "panel" }, h("h2", {}, "Best fitness so far"), chart),
    h("div", { class: "panel" }, h("div", { class: "row" }, h("h2", {}, "A look inside"), h("span", { class: "spacer" }), watch),
      h("p", { class: "muted" }, "Replays the best candidate of the generation that just finished, without disturbing the run."), replay),
    h("div", { class: "panel" }, table));

  async function update() {
    let job;
    try { job = await api("jobs/" + id); } catch (error) { showError(error); return; }
    const active = ["running", "queued", "paused"].includes(job.state);
    const act = async action => { await api(`jobs/${id}/${action}`, {}); update(); };
    fill(head, 
      h("div", { class: "row" }, h("h1", {}, job.name), stateBadge(job.state), h("span", { class: "spacer" }),
        job.state === "running" ? h("button", { onclick: () => act("pause") }, "Pause") : null,
        job.state === "paused" ? h("button", { onclick: () => act("resume") }, "Resume") : null,
        active ? h("button", { class: "danger", onclick: () => act("stop") }, "Stop") : null,
        !active && job.runsFinished > 0 ? h("a", { class: "button", href: "#/results/" + job.name }, "Open the results") : null),
      h("div", { class: "row", style: "margin:8px 0 16px" },
        h("div", { class: "progress", style: "flex:1" }, h("i", { style: `width:${Math.round(job.progress * 100)}%` })),
        h("span", { class: "muted" }, `${job.runsFinished} of ${job.runsTotal} runs finished`)),
      job.error ? h("div", { class: "status error" }, job.error) : null);

    // One colour per variant; with a single variant, one colour per run.
    const series = [];
    const single = job.variants.length === 1;
    job.variants.forEach((variant, v) => {
      let named = false; // with several variants the legend names each variant once; further runs are thin lines
      variant.runs.forEach(run => {
        if (run.bestCurve.length === 0) return;
        series.push({
          name: single ? "run " + run.run : variant.label, values: run.bestCurve,
          colourIndex: single ? run.run % 8 : v, faint: !single && named,
        });
        named = true;
      });
    });
    const planned = Math.max(1, ...job.variants.flatMap(v => v.runs.map(r => r.planned)));
    if (series.length) FrevoCharts.lines(chart, { series: series.slice(-40), length: planned });
    else fill(chart, h("div", { class: "empty" }, "Waiting for the first generation …"));

    fill(table, h("table", {},
      h("tr", {}, single ? null : h("th", {}, "variant"), h("th", {}, "run"), h("th", {}, "state"),
        h("th", { class: "num" }, "generation"), h("th", { class: "num" }, "best fitness")),
      job.variants.flatMap((variant, v) => variant.runs.map(run => h("tr", {},
        single ? null : h("td", {}, h("span", { class: "swatch", style: `background:${FrevoCharts.colour(v)}` }), variant.label),
        h("td", {}, run.run), h("td", {}, stateBadge(run.state)),
        h("td", { class: "num" }, run.planned ? `${run.generations} / ${run.planned}` : "–"),
        h("td", { class: "num" }, num(run.best)))))));
    watch.disabled = !active;
    if (active) refresh = setTimeout(update, 800);
  }
  update();
}

// ------------------------------------------------------------------ results

async function viewResults() {
  const list = await api("results");
  fill(main, h("h1", {}, "Results"),
    h("p", { class: "lead" }, "Everything stored in the results directory, whether it was started here or from the command line."),
    list.length === 0 ? h("div", { class: "panel empty" }, "No results yet.")
      : h("div", { class: "panel" }, h("table", {},
        h("tr", {}, h("th", {}, "experiment"), h("th", { class: "num" }, "variants"), h("th", { class: "num" }, "runs"), h("th", {}, "last run")),
        list.map(r => h("tr", { class: "clickable", onclick: () => { location.hash = "#/results/" + r.name; } },
          h("td", {}, h("b", {}, r.name)), h("td", { class: "num" }, r.variants), h("td", { class: "num" }, r.runs),
          h("td", {}, new Date(r.modified).toLocaleString()))))));
}

/**
 * The export of one candidate: on the left the exported JavaScript at work
 * (move a sensor, see the actions), on the right the code in the chosen
 * language to copy or download.
 */
function deployPanel(code, live, chooseLanguage) {
  // --- try it: the JavaScript export, run by this page
  const Controller = new Function(live.source + "\nreturn Controller;")();
  const controller = new Controller();
  const deviation = controller.selfTest();
  const values = live.ranges.map(([low, high]) => (low + high) / 2);
  const bars = live.outputs.map(() => h("i"));
  const readings = live.outputs.map(() => h("span", { class: "num" }, "–"));
  const counter = h("span", { class: "muted" });
  let steps = 0;
  function step() {
    const outputs = controller.step(values);
    outputs.forEach((value, o) => {
      bars[o].style.width = (Math.max(0, Math.min(1, value)) * 100).toFixed(1) + "%";
      readings[o].textContent = value.toFixed(3);
    });
    counter.textContent = `${++steps} decision${steps === 1 ? "" : "s"} since the reset`;
  }
  function reset() {
    controller.reset();
    steps = 0;
    step();
  }
  const sliders = live.inputs.map((name, i) => {
    let [low, high] = live.ranges[i];
    if (!(high > low)) { low -= 1; high += 1; }
    const margin = (high - low) * 0.1, reading = h("span", { class: "num" }, num(values[i]));
    return h("label", {}, h("span", { class: "name", title: name }, name),
      h("input", {
        type: "range", min: low - margin, max: high + margin, step: (high - low) / 200, value: values[i],
        oninput: event => { values[i] = Number(event.target.value); reading.textContent = num(values[i]); step(); }
      }), reading);
  });
  const tryIt = h("div", { class: "tryit" },
    h("h3", {}, "Try it"),
    h("p", { class: "muted" }, "This is the exported JavaScript running in your browser. Every move of a slider is one decision of the controller" +
      " — one with memory may answer the same inputs differently over time."),
    h("div", { class: "io" }, h("div", {}, h("div", { class: "muted" }, "sensors"), sliders),
      h("div", {}, h("div", { class: "muted" }, "actions (0 … 1)"),
        live.outputs.map((name, o) => h("label", {}, h("span", { class: "name", title: name }, name), h("span", { class: "meter" }, bars[o]), readings[o])))),
    h("div", { class: "row" }, h("button", { class: "small", onclick: step }, "Decide again"), h("button", { class: "small", onclick: reset }, "Reset"), counter),
    h("div", { class: "status " + (deviation < 1e-4 ? "ok" : "error") },
      deviation < 1e-4 ? `Self test passed: over ${live.selfTestSteps} recorded decisions the exported code answers exactly like the controller in FREVO.`
        : `Self test failed: the exported code deviates by ${num(deviation)}.`));
  step();

  // --- the code
  const chosen = code.languages.find(l => l.key === code.language);
  const copied = h("span", { class: "muted" });
  const download = () => {
    const link = h("a", { href: URL.createObjectURL(new Blob([code.source], { type: "text/plain" })), download: code.file });
    link.click();
    URL.revokeObjectURL(link.href);
  };
  const source = h("div", { class: "code" },
    h("h3", {}, "Take it with you"),
    h("div", {}, code.languages.map(l => h("span", {
      class: "pill" + (l.key === code.language ? " selected" : ""), title: l.description, onclick: () => chooseLanguage(l.key)
    }, l.title))),
    h("p", { class: "muted" }, chosen.description, " To check it on the target: ", h("code", {}, code.selfTest), "."),
    code.precisionLoss > 1e-3 ? h("div", { class: "status note" },
      `This language calculates with single precision, which changes the outputs of this controller by up to ${num(code.precisionLoss)}. The self test in the file allows for that.`) : null,
    h("div", { class: "row" }, h("button", { class: "primary small", onclick: download }, "Download " + code.file),
      h("button", { class: "small", onclick: async () => { await navigator.clipboard.writeText(code.source); copied.textContent = "copied"; } }, "Copy"), copied,
      h("span", { class: "spacer" }), h("span", { class: "muted" }, `${code.source.split("\n").length} lines`)),
    h("pre", {}, code.source));
  return h("div", { class: "deploy-grid" }, tryIt, source);
}

async function viewResult(name) {
  const summary = await api("results/summary?name=" + encodeURIComponent(name));
  const groups = summary.groups;
  const solvable = groups.some(g => g.solved !== null);
  const convergence = h("div"), spread = h("div"), detail = h("div");
  const params = v => `name=${encodeURIComponent(name)}&variant=${encodeURIComponent(v)}`;

  async function openRun(group, runIndex) {
    const base = `${params(group.variant)}&run=${runIndex}`;
    const run = await api("results/run?" + base);
    const populations = Object.keys(run.populations);
    let population = populations[0], seed = 1, last = { rank: 0 };
    const curve = h("div"), stage = h("div", { class: "replay" }), picks = h("div"), who = h("div", { class: "muted" });

    async function show(query) {
      last = query;
      const what = "generation" in query ? `generation=${query.generation}` : `rank=${query.rank}`;
      try {
        const data = await api(`results/replay?${base}&population=${encodeURIComponent(population)}&${what}&seed=${seed}`);
        who.textContent = ("generation" in query ? `Champion of generation ${data.candidate.generation}` : `Final candidate ${query.rank + 1}`) +
          ` · fitness ${num(data.candidate.fitness)} · ${data.candidate.summary}`;
        FrevoPlayer.mount(stage, data);
      } catch (error) {
        fill(stage, h("div", { class: "status error" }, error.message));
      }
      drawPicks();
      drawDeploy();
    }
    function drawPicks() {
      const champions = run.champions.filter(c => c.population === population);
      const shown = champions.length > 14 ? champions.filter((c, i) => i % Math.ceil(champions.length / 14) === 0 || i === champions.length - 1) : champions;
      fill(picks, 
        populations.length > 1 ? h("div", { class: "row", style: "margin-bottom:8px" }, h("span", { class: "muted" }, "Side:"),
          populations.map(p => h("span", { class: "pill" + (p === population ? " selected" : ""), onclick: () => { population = p; drawCurve(); show({ rank: 0 }); } }, p))) : null,
        h("div", {}, h("span", { class: "muted" }, "How it got there — the champion as of generation: "),
          shown.map(c => h("span", {
            class: "pill" + (last.generation === c.generation ? " selected" : ""), title: "fitness " + num(c.fitness),
            onclick: () => show({ generation: c.generation })
          }, c.generation))),
        h("div", {}, h("span", { class: "muted" }, "Final population, best first: "),
          run.populations[population].slice(0, 12).map((c, i) => h("span", {
            class: "pill" + (last.rank === i ? " selected" : ""), title: c.summary, onclick: () => show({ rank: i })
          }, num(c.fitness)))),
        h("div", { class: "row" }, h("button", { class: "small", onclick: () => { seed++; show(last); } }, "Other conditions"),
          h("span", { class: "muted" }, `Replay seed ${seed}. A good controller should also do well in situations it was not tested on.`)));
    }
    // Use this controller: the candidate as source code, and the exported JavaScript running right here.
    let language = "c";
    const deploy = h("div");
    const deployBox = h("details", { class: "deploy", ontoggle: () => drawDeploy() },
      h("summary", {}, "Use this controller outside FREVO: export it as source code"), deploy);
    async function drawDeploy() {
      if (!deployBox.open) return;
      const what = "generation" in last ? `generation=${last.generation}` : `rank=${last.rank}`;
      const query = `results/export?${base}&population=${encodeURIComponent(population)}&${what}`;
      try {
        const [code, live] = await Promise.all([api(`${query}&language=${language}`), api(`${query}&language=javascript`)]);
        fill(deploy, deployPanel(code, live, key => { language = key; drawDeploy(); }));
      } catch (error) {
        fill(deploy, h("div", { class: "status note" }, error.message));
      }
    }
    function drawCurve() {
      const prefix = population ? population + "." : "";
      const column = n => run.rows.map(r => r[run.columns.indexOf(prefix + n)]);
      FrevoCharts.lines(curve, { series: [{ name: "best", values: column("best") }, { name: "mean of the population", values: column("mean"), colourIndex: 2 }], height: 220 });
    }
    fill(detail, h("div", { class: "panel" },
      h("div", { class: "row" }, h("h2", {}, `${group.label} · run ${runIndex}`), h("span", { class: "muted" }, "seed " + run.seed),
        h("span", { class: "spacer" }),
        group.runs > 1 ? Array.from({ length: group.runs }, (_, i) => h("span", { class: "pill" + (i === runIndex ? " selected" : ""), onclick: () => openRun(group, i) }, "run " + i)) : null),
      curve, h("h3", { style: "margin-top:14px" }, "Replay"), picks, who, stage, deployBox,
      h("details", { style: "margin-top:12px" }, h("summary", {}, "Settings of this run"), h("pre", {}, run.settings))));
    drawCurve();
    show({ rank: 0 });
    detail.scrollIntoView({ behavior: "smooth", block: "start" });
  }

  let tested = null; // the answer of results/retest: the winners on situations they have not seen
  const row = (g, i) => h("tr", { class: "clickable", title: "open a run of this variant", onclick: () => openRun(g, 0) },
    h("td", {}, h("span", { class: "swatch", style: `background:${FrevoCharts.colour(i)}` }), h("b", {}, g.label)),
    h("td", { class: "num" }, g.runs),
    tested ? [h("td", { class: "num strong" }, num(tested.groups[i].mean)), h("td", { class: "num" }, num(tested.groups[i].deviation))] : null,
    h("td", { class: "num" }, num(g.mean)), h("td", { class: "num" }, num(g.deviation)),
    h("td", { class: "num" }, num(g.median)), h("td", { class: "num" }, num(g.min)), h("td", { class: "num" }, num(g.max)),
    solvable ? h("td", { class: "num" }, g.solved === null ? "" : `${Math.round(g.solved * g.runs)} of ${g.runs}`) : null,
    solvable ? h("td", { class: "num" }, g.evaluationsToSolve === null ? "–" : Math.round(g.evaluationsToSolve).toLocaleString("en-US")) : null,
    h("td", { class: "num" }, Math.round(g.evaluations).toLocaleString("en-US")), h("td", { class: "num" }, g.seconds.toFixed(1)));

  const table = h("table"), retestBox = h("div", { class: "retest" });
  function drawTable() {
    fill(table,
      h("tr", {}, h("th", {}, groups.length > 1 ? "variant" : "experiment"), h("th", { class: "num" }, "runs"),
        tested ? [h("th", { class: "num", title: `the best candidate of every run on ${tested.trials} situations it has not seen` }, "tested again: mean"),
          h("th", { class: "num" }, "deviation")] : null,
        h("th", { class: "num", title: "best fitness in the last generation, averaged over the runs" }, "final best: mean"),
        h("th", { class: "num" }, "deviation"), h("th", { class: "num" }, "median"), h("th", { class: "num" }, "worst"), h("th", { class: "num" }, "best"),
        solvable ? h("th", { class: "num" }, "solved") : null, solvable ? h("th", { class: "num" }, "evaluations to solve") : null,
        h("th", { class: "num", title: "simulations per run: the fair measure of effort" }, "evaluations"), h("th", { class: "num" }, "seconds per run")),
      groups.map(row));
  }
  /** On a noisy problem the final best is partly luck; testing the winners again tells how good they really are. */
  function drawRetest(state) {
    fill(retestBox, !summary.noisy ? null : tested
      ? h("p", { class: "muted" }, `“Tested again” is the best candidate of every run on ${tested.trials} situations it has not seen: the number to compare.`)
      : h("div", { class: "row" },
        h("button", { class: "primary small", disabled: state === "busy", onclick: retest }, state === "busy" ? "Testing …" : "Test the winners again"),
        h("span", { class: "muted" }, "The situations of this problem change from generation to generation, so the final best is partly luck. " +
          "Test the best candidate of every run on 100 new situations before you compare.")),
      state instanceof Error ? h("div", { class: "status error" }, state.message) : null);
  }
  async function retest() {
    drawRetest("busy");
    try {
      tested = await api("results/retest?trials=100&name=" + encodeURIComponent(name));
      drawTable();
      drawRetest();
      drawSpread();
    } catch (error) {
      drawRetest(error);
    }
  }

  fill(main, 
    h("div", { class: "row" }, h("h1", {}, name), name === summary.problem ? null : h("span", { class: "muted" }, summary.problem),
      h("span", { class: "spacer" }),
      h("button", { class: "danger small", onclick: async () => {
        if (!confirm(`Delete the stored results of "${name}"?`)) return;
        await api("results/delete?name=" + encodeURIComponent(name), {});
        location.hash = "#/results";
      } }, "Delete")),
    h("div", { class: "panel" }, table, retestBox),
    h("div", { class: "panel" }, h("h2", {}, "How fast: best fitness over the generations"),
      h("p", { class: "muted" }, groups[0].runs > 1 ? "Mean of the runs; the band is one standard deviation, limited to what runs actually reached." : "One run."), convergence),
    h("div", { class: "panel" }, spread),
    detail,
    h("details", { class: "panel" }, h("summary", {}, "Settings"), h("pre", {}, summary.settings)));
  drawTable();

  const shown = groups.slice(0, 8);
  FrevoCharts.lines(convergence, {
    holdLast: true,
    series: shown.map(g => ({
      name: g.label, values: g.meanCurve,
      low: g.meanCurve.map((m, i) => Math.max(m - g.deviationCurve[i], g.minCurve[i])),
      high: g.meanCurve.map((m, i) => Math.min(m + g.deviationCurve[i], g.maxCurve[i])),
    }))
  });
  function drawSpread() {
    const chart = h("div");
    fill(spread, h("h2", {}, tested ? "How reliable: every run's winner, tested again" : "How reliable: the final result of every run"),
      h("p", { class: "muted" }, "One dot per run, the bar marks the mean. Click a dot to open that run."), chart);
    FrevoCharts.strip(chart, {
      rows: shown.map((g, i) => ({ name: g.label, values: tested ? tested.groups[i].scores : g.finals, mean: tested ? tested.groups[i].mean : g.mean, group: g })),
      onPick: (r, i) => openRun(r.group, i)
    });
  }
  drawSpread();
  drawRetest();
  if (groups.length > 8) convergence.append(h("p", { class: "muted" }, "The charts show the first eight variants; the table has all."));
}

// --------------------------------------------------------------- components

function viewComponents() {
  const title = { problem: "Problems", representation: "Representations", method: "Methods", ranking: "Rankings" };
  fill(main, h("h1", {}, "Components"),
    h("p", { class: "lead" }, "Everything an experiment can be put together from, with all settings. In an experiment file a setting is written ",
      h("code", {}, "problem.steps = 500"), " or, addressed to one component, ", h("code", {}, "CartPole.steps = 500"), "."),
    KINDS.map(kind => h("div", { class: "panel reference" }, h("h2", {}, title[kind]),
      catalogue[kind].map(c => [h("h3", {}, c.name), h("p", {}, c.doc),
        c.parameters.map(p => h("div", { class: "setting" }, h("label", {}, p.name),
          h("code", {}, p.default === "" ? "(empty)" : p.default),
          h("div", { class: "doc" }, p.doc + (p.choices.length ? " One of " + p.choices.join(", ") + "." : ""))))]))));
}

// -------------------------------------------------------------------- route

async function route() {
  clearTimeout(refresh);
  const parts = (location.hash || "#/new").slice(2).split("/");
  for (const link of document.querySelectorAll("nav a")) link.classList.toggle("active", link.dataset.view === parts[0]);
  try {
    if (!catalogue) [catalogue, examples] = await Promise.all([api("components"), api("examples")]);
    if (parts[0] === "runs") await (parts[1] ? viewRun(Number(parts[1])) : viewRuns());
    else if (parts[0] === "results") await (parts[1] ? viewResult(decodeURIComponent(parts[1])) : viewResults());
    else if (parts[0] === "components") viewComponents();
    else viewNew();
  } catch (error) {
    fill(main, h("div", { class: "status error" }, String(error.message || error)));
  }
}

async function badge() {
  try {
    const jobs = await api("jobs");
    const active = jobs.filter(j => ["running", "queued", "paused"].includes(j.state)).length;
    const node = document.getElementById("running-badge");
    node.hidden = active === 0;
    node.textContent = active;
  } catch (error) { /* the server is gone; the views report it */ }
}

window.addEventListener("hashchange", route);
route();
badge();
setInterval(badge, 3000);
