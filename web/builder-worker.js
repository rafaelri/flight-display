// Builder worker: javac + checker + TeaVM, all in this worker. Only the newest request is built.
const V = new URL(self.location.href).searchParams.get("v") || "dev";
const versioned = (path) => new URL(`${path}?v=${V}`, self.location.href).href;
const bin = async (path) => new Int8Array(await (await fetch(versioned(path))).arrayBuffer());

let compiler;
let check;
let diagnostics = [];
let pending = null;
let busy = false;

const ready = (async () => {
  const [{ load }, checker, sdk, classlib, simJar] = await Promise.all([
    import(versioned("teavm/compiler.wasm-runtime.js")),
    import(versioned("checker.js")),
    bin("teavm/compile-classlib-teavm.bin"),
    bin("teavm/runtime-classlib-teavm.bin"),
    bin("sim.jar"),
  ]);
  check = checker.check;
  const mod = await load(versioned("teavm/compiler.wasm"));
  compiler = mod.exports.createCompiler();
  compiler.onDiagnostic((d) => diagnostics.push(d));
  compiler.setSdk(sdk);
  compiler.setTeaVMClasslib(classlib);
  compiler.addJarFile(simJar);
})();

ready.then(
  () => self.postMessage({ type: "ready" }),
  (e) => self.postMessage({ type: "fatal", message: `Internal error: ${e && e.message || e}` }),
);

self.onmessage = (e) => {
  if (e.data.type !== "build") return;
  pending = e.data; // replaces any older queued request
  if (!busy) drain();
};

async function drain() {
  busy = true;
  try {
    await ready;
    while (pending) {
      const request = pending;
      pending = null;
      const result = await build(request.source);
      result.generation = request.generation;
      self.postMessage(result, result.wasm ? [result.wasm.buffer] : []);
    }
  } finally {
    busy = false;
  }
}

function errorsOf(type) {
  return diagnostics
    .filter((d) => d.type === type && String(d.severity).toLowerCase() === "error")
    .map((d) => (type === "javac" && d.lineNumber > 0 ? `Line ${d.lineNumber}: ${d.message}` : d.message));
}

async function build(source) {
  try {
    diagnostics = [];
    compiler.clearSourceFiles();
    compiler.clearOutputFiles();
    compiler.addSourceFile("FlightBoard.java", source);
    if (!compiler.compile()) {
      return { type: "result", ok: false, messages: errorsOf("javac").join("\n") || "Compilation failed" };
    }
    const problems = [];
    for (const name of compiler.listOutputFiles()) {
      const found = check(name, compiler.getOutputFile(name));
      if (found) problems.push(...found.split("\n"));
    }
    if (problems.length) {
      return { type: "result", ok: false, messages: [...new Set(problems)].sort().join("\n") };
    }
    if (!(await compiler.generateWebAssembly({ outputName: "app", mainClass: "board.sim.Main" }))) {
      const msgs = diagnostics.filter((d) => String(d.severity).toLowerCase() === "error").map((d) => d.message);
      return { type: "result", ok: false, messages: msgs.join("\n") || "TeaVM could not build the program" };
    }
    return { type: "result", ok: true, messages: "", wasm: compiler.getWebAssemblyOutputFile("app.wasm") };
  } catch (e) {
    return { type: "result", ok: false, messages: `Internal error: ${e && e.message || e}` };
  }
}
