// Simulation worker: runs one compiled program. Terminated (never reused) when a new build arrives.
const V = new URL(self.location.href).searchParams.get("v") || "dev";
const OUTPUT_CHUNK_CAP = 100_000;
const FLUSH_MS = 100;

let chunk = "";
let lastFlush = 0;

function flush() {
  if (chunk) self.postMessage({ type: "output", text: chunk });
  chunk = "";
  lastFlush = performance.now();
}

// TeaVM hands over one UTF-16 code unit per call. Flush by time even while Java code is busy-looping,
// because timers can't fire then.
function putchar(c) {
  chunk += String.fromCharCode(c);
  if (chunk.length > OUTPUT_CHUNK_CAP) chunk = chunk.slice(-OUTPUT_CHUNK_CAP);
  if (c === 10 && performance.now() - lastFlush > FLUSH_MS) flush();
}
setInterval(flush, FLUSH_MS);

self.__commands = [];

// A Wasm trap or JS error in a Java thread (e.g. endless recursion) escapes TeaVM's scheduler, so the
// try/catch around main() never sees it. Report it once so the page can say the simulation crashed.
let crashed = false;
function reportCrash(message) {
  if (crashed) return;
  crashed = true;
  flush();
  self.postMessage({ type: "crashed", message: String(message || "unknown error") });
}
self.addEventListener("error", (ev) => {
  ev.preventDefault();
  reportCrash(ev.error && ev.error.message || ev.message);
});
self.addEventListener("unhandledrejection", (ev) => {
  ev.preventDefault();
  reportCrash(ev.reason && ev.reason.message || ev.reason);
});

self.onmessage = async (e) => {
  const m = e.data;
  if (m.type === "cmd") {
    self.__commands.push(m.cmd); // add, remove, autoAdd:1|0, autoRemove:1|0
  } else if (m.type === "start") {
    try {
      const { load } = await import(new URL(`teavm/compiler.wasm-runtime.js?v=${V}`, self.location.href).href);
      const app = await load(m.wasm, {
        installImports(o) {
          o.teavmConsole.putcharStdout = putchar;
          o.teavmConsole.putcharStderr = putchar;
        },
      });
      app.exports.main([]);
    } catch (err) {
      reportCrash(err && err.message || err);
    }
  }
};
