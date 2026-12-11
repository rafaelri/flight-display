// Page: editor, storage, painting, output and the two workers. Never runs student code.
const V = new URL(import.meta.url).searchParams.get("v") || "dev";
const versioned = (path) => `${path}?v=${V}`;

const STORAGE_KEY = "flight-display.source";
const DEBOUNCE_MS = 1500;
const WATCHDOG_MS = 3000; // after the first frame
const FIRST_FRAME_MS = 8000; // loading the program counts here, so a slow machine is not "not responding"
const OUTPUT_CAP = 100_000;
const STATUS = {
  preparing: "Preparing compiler…",
  building: "Building…",
  built: (t) => `✔ Built ${t} — board restarted`,
  restarted: (t) => `✔ Board restarted ${t}`,
  failedRunning: "✘ Not built — previous version still running",
  failedNothing: "✘ Not built — no board running yet",
  stalled: "Simulation not responding — busy loop or deadlock?",
  crashed: (why) => `✘ Simulation crashed — ${why}`,
  flag: (f) => `⚠ ${f}`,
  editorFailed: "✘ Editor failed to load — check your connection and reload.",
};
const STORAGE_BLOCKED = "Your browser is blocking storage — your work will not be saved";
const NO_CLIPBOARD = "Copy and paste are disabled in the editor.";

const $ = (id) => document.getElementById(id);

// ---------- storage ----------
let storageOk = true;
function loadSaved() {
  try {
    return localStorage.getItem(STORAGE_KEY);
  } catch {
    storageOk = false;
    $("notice").textContent = STORAGE_BLOCKED;
    return null;
  }
}
function save(text) {
  if (!storageOk) return;
  try {
    localStorage.setItem(STORAGE_KEY, text);
  } catch {
    storageOk = false;
    $("notice").textContent = STORAGE_BLOCKED;
  }
}

// ---------- output (batched, capped) ----------
let pendingOutput = "";
function appendOutput(text) {
  pendingOutput += text;
  if (pendingOutput.length > OUTPUT_CAP) pendingOutput = pendingOutput.slice(-OUTPUT_CAP);
}
function clearOutput() {
  pendingOutput = "";
  $("output").textContent = "";
}
function flushOutput() {
  if (!pendingOutput) return;
  const el = $("output");
  const atBottom = el.scrollTop + el.clientHeight >= el.scrollHeight - 4;
  el.textContent = (el.textContent + pendingOutput).slice(-OUTPUT_CAP);
  pendingOutput = "";
  if (atBottom) el.scrollTop = el.scrollHeight;
}

// ---------- frames ----------
const EMPTY_ROW = " ".repeat(30);
const EMPTY = { adding: 0, removing: 0, waiting: 0, full: false, corrupt: [], flags: [], rows: Array(20).fill(EMPTY_ROW) };

/** "adding|removing|waiting|full|corrupt|flags\nrow0\n…row19" — flags may contain "|", so split only 5 times. */
function decodeFrame(data) {
  const nl = data.indexOf("\n");
  const head = data.slice(0, nl);
  const parts = [];
  let rest = head;
  for (let i = 0; i < 5; i++) {
    const bar = rest.indexOf("|");
    parts.push(rest.slice(0, bar));
    rest = rest.slice(bar + 1);
  }
  return {
    adding: Number(parts[0]),
    removing: Number(parts[1]),
    waiting: Number(parts[2]),
    full: parts[3] === "1",
    corrupt: parts[4] ? parts[4].split(",").map(Number) : [],
    flags: rest ? rest.split("\t") : [],
    rows: data.slice(nl + 1).split("\n"),
  };
}

// ---------- status ----------
let buildStatus = STATUS.preparing;
let frame = EMPTY;
let firstFrameSeen = false;
let lastFrameAt = 0;
let simWorker = null;
let simEverRan = false;
let simCrash = null; // why the running simulation died, or null
let reportedFlags = new Set();

function currentStatus() {
  const builtOk = buildStatus.startsWith("✔");
  if (simCrash && builtOk) return STATUS.crashed(simCrash); // a newer build status wins
  if (simWorker && !simCrash) {
    const limit = firstFrameSeen ? WATCHDOG_MS : FIRST_FRAME_MS;
    if (performance.now() - lastFrameAt > limit) return STATUS.stalled;
  }
  if (builtOk && frame.flags.length) return STATUS.flag(frame.flags[0]);
  return buildStatus;
}

// ---------- painting ----------
const B = { COLS: 30, ROWS: 20, CW: 22, CH: 30, PAD: 30, TITLE: 50 };
const ctx = $("board").getContext("2d");

function paintBoard() {
  const { COLS, ROWS, CW, CH, PAD, TITLE } = B;
  const W = ctx.canvas.width, H = ctx.canvas.height;
  ctx.fillStyle = "#0b0c0e";
  ctx.fillRect(0, 0, W, H);
  ctx.fillStyle = "#14161a";
  ctx.fillRect(PAD - 10, TITLE + PAD - 10, COLS * CW + 20, ROWS * CH + 20);
  ctx.font = 'bold 22px "JetBrains Mono", monospace';
  ctx.textBaseline = "middle";
  ctx.fillStyle = "#9aa3ad";
  ctx.fillText("DEPARTURES", PAD, TITLE / 2 + 12);
  const corrupt = new Set(frame.corrupt);
  for (let r = 0; r < ROWS; r++) {
    const y = TITLE + PAD + r * CH;
    const row = frame.rows[r] || EMPTY_ROW;
    for (let c = 0; c < COLS; c++) {
      const x = PAD + c * CW;
      ctx.fillStyle = corrupt.has(r) ? "#a32020" : "#1c1f24";
      ctx.fillRect(x + 1, y + 1, CW - 2, CH - 2);
      const ch = row[c] || " ";
      if (ch !== " ") {
        ctx.fillStyle = "#ffd84a";
        ctx.fillText(ch, x + 4, y + CH / 2 + 1);
      }
    }
  }
}

function paintControls() {
  $("add").disabled = !simWorker || frame.full;
  const text = `adding: ${frame.adding}  removing: ${frame.removing}  waiting: ${frame.waiting}`;
  if ($("counters").textContent !== text) $("counters").textContent = text;
}

function animate() {
  paintBoard();
  paintControls();
  flushOutput();
  const s = currentStatus();
  if ($("status").textContent !== s) $("status").textContent = s;
  requestAnimationFrame(animate);
}

// ---------- simulation worker ----------
let lastWasm = null; // the last successful build, kept for "Restart board"

function send(cmd) {
  if (simWorker) simWorker.postMessage({ type: "cmd", cmd });
}

function startSimulation(wasm) {
  if (simWorker) simWorker.terminate();
  clearOutput();
  frame = EMPTY;
  window.__lastFrame = EMPTY;
  firstFrameSeen = false;
  reportedFlags = new Set();
  simCrash = null;
  lastFrameAt = performance.now();
  $("auto-add").checked = false;
  $("auto-remove").checked = false;
  const worker = new Worker(versioned("sim-worker.js"), { type: "module" });
  worker.onmessage = (e) => {
    if (worker !== simWorker) return; // message from a terminated simulation
    const m = e.data;
    if (m.type === "frame") {
      frame = decodeFrame(m.data);
      window.__lastFrame = frame;
      firstFrameSeen = true;
      lastFrameAt = performance.now();
      for (const f of frame.flags) {
        if (!reportedFlags.has(f)) {
          reportedFlags.add(f);
          appendOutput(`${f}\n`);
        }
      }
    } else if (m.type === "output") {
      appendOutput(m.text);
    } else if (m.type === "crashed") {
      reportCrash(m.message);
    }
  };
  // Anything the worker itself could not catch (it normally reports "crashed" first).
  worker.onerror = (ev) => {
    ev.preventDefault();
    if (worker === simWorker) reportCrash(ev.message || "unknown error");
  };
  simWorker = worker;
  simEverRan = true;
  const copy = wasm.slice(); // the original stays here for "Restart board"
  worker.postMessage({ type: "start", wasm: copy, version: V }, [copy.buffer]);
}

function reportCrash(message) {
  if (simCrash) return; // report the first failure only
  const why = String(message).split("\n")[0].replace(/^Uncaught /, "").slice(0, 120) || "unknown error";
  simCrash = why;
  appendOutput(`Program stopped: ${why}\n`);
}

// ---------- builder worker ----------
let generation = 0;
let builderReady = false;
const builder = new Worker(versioned("builder-worker.js"), { type: "module" });
builder.onmessage = (e) => {
  const m = e.data;
  if (m.type === "ready") {
    builderReady = true;
    requestBuild();
  } else if (m.type === "result") {
    if (m.generation !== generation) return; // superseded by a newer edit
    window.__results = (window.__results || 0) + 1; // test hook: number of build results applied
    if (m.ok) {
      lastWasm = m.wasm;
      startSimulation(m.wasm);
      buildStatus = STATUS.built(new Date().toTimeString().slice(0, 8));
    } else {
      buildStatus = simEverRan && !simCrash ? STATUS.failedRunning : STATUS.failedNothing;
      clearOutput();
      appendOutput(m.messages + "\n");
    }
  } else if (m.type === "fatal") {
    buildStatus = "✘ The compiler could not start";
    appendOutput(m.message + "\n");
  }
};

function requestBuild() {
  if (!builderReady || !view) return; // both the compiler and the editor must be up
  generation++;
  buildStatus = STATUS.building;
  builder.postMessage({ type: "build", generation, source: getText() });
}

// ---------- editor ----------
let view;
let debounce = null;
function getText() {
  return view.state.doc.toString();
}
function setText(text) {
  view.dispatch({ changes: { from: 0, to: view.state.doc.length, insert: text } });
}
function onEdit() {
  save(getText()); // every change, so a reload right after typing loses nothing
  clearTimeout(debounce);
  debounce = setTimeout(requestBuild, DEBOUNCE_MS);
}
addEventListener("pagehide", () => { if (view) save(getText()); });

// ---------- no copy/paste (a deterrent; devtools can still get around it) ----------
let noticeTimer;
function blockClipboard(event) {
  event.preventDefault();
  if (storageOk) {
    $("notice").textContent = NO_CLIPBOARD;
    clearTimeout(noticeTimer);
    noticeTimer = setTimeout(() => { if (storageOk) $("notice").textContent = ""; }, 3000);
  }
  return true;
}

// ---------- controls ----------
$("add").onclick = () => send("add");
$("remove").onclick = () => send("remove");
$("auto-add").onchange = (e) => send(`autoAdd:${e.target.checked ? 1 : 0}`);
$("auto-remove").onchange = (e) => send(`autoRemove:${e.target.checked ? 1 : 0}`);
$("restart").onclick = () => {
  if (!lastWasm) return;
  startSimulation(lastWasm);
  if (buildStatus.startsWith("✔")) buildStatus = STATUS.restarted(new Date().toTimeString().slice(0, 8));
};

async function start() {
  requestAnimationFrame(animate);
  let modules;
  try {
    modules = await Promise.all([
      import("https://esm.sh/codemirror@6.0.1"),
      import("https://esm.sh/@codemirror/lang-java@6.0.1"),
      fetch(versioned("FlightBoard.java")).then((r) => r.text()),
      document.fonts.load('bold 22px "JetBrains Mono"'),
    ]);
  } catch (e) {
    buildStatus = STATUS.editorFailed;
    appendOutput(`${e && e.message || e}\n`);
    return;
  }
  const [{ EditorView, basicSetup }, { java }, template] = modules;
  const saved = loadSaved();
  view = new EditorView({
    doc: saved ?? template,
    extensions: [basicSetup, java(),
      EditorView.domEventHandlers({
        copy: blockClipboard, cut: blockClipboard, paste: blockClipboard,
        drop: blockClipboard, dragstart: blockClipboard,
      }),
      EditorView.updateListener.of((u) => { if (u.docChanged) onEdit(); })],
    parent: $("editor"),
  });
  $("reset").onclick = () => {
    if (confirm("Replace your code with the original template? This cannot be undone.")) setText(template);
  };
  window.__template = template;
  window.__editor = { getText, setText };
  requestBuild(); // no-op if the builder isn't ready yet; it builds when it reports ready
}

window.__lastFrame = EMPTY;
start();
