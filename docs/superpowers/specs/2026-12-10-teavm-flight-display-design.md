# Flight Display on TeaVM — Design

Date: 2026-12-10

## Intent

The flight-display exercise (`../flight-display`, Java/Swing,
`se.chalmers.cse`) is moving to the browser, built the same way as the
TeaVM single-lane bridge (`/home/cesar/fccpd/single-lane-bridge/single-lane-bridge-teavm`).

- Students edit **one class only**, the high-level display. In this project it is
  called `FlightBoard`.
- They may use only basic Java plus `synchronized`, `wait` and `notify`/`notifyAll`.
- They see it drive an airport departures board immediately.
- Their work is saved in the browser.

The template they start from works, but it is **not thread-safe**. The student's
job is to:

- make `addRow`/`deleteRow` safe when several threads call them;
- make `deleteRow` wait while the board is empty, instead of silently doing nothing.

The simulation shows them when the board gets corrupted.

The original project is not reused:

- no `se.chalmers.cse` namespace;
- no Swing;
- no copied code.

The template is a fresh rewrite of the same idea: rows stored in an array,
`addRow` writes the row and flashes it, and `deleteRow` shifts the rows up.

## Goals

- **Hosting.** Fully client-side, hosted on GitHub Pages and deployed by
  GitHub Actions.
- **One page.**
  - A CodeMirror 6 Java editor showing `FlightBoard`, next to the running board.
  - Board controls below it.
  - A status/output area at the bottom.
- **Rebuild on edit.** Editing triggers a rebuild about 1.5 s after typing stops.
  A successful build restarts the board with the new class, empty.
- **Saved in the browser.** The source is saved on every change and restored on
  the next visit, even if it doesn't compile.
- **Rules enforced strictly.** The same rules as the bridge: the same allowlist
  checker, and anything outside it is rejected with a message naming the
  culprit. In addition:
  - the student class must implement `HighLevelDisplay`;
  - it must have a public no-argument constructor.
- **Driving the board.** Two buttons and two toggles:
  - **Add flight** and **Remove first** each start a one-off call on a fresh
    thread.
  - **Auto add** and **Auto remove** each run a thread that calls the method
    in a loop, with short random pauses (the behaviour `Main3` intended).
- **Corruption shown.** The simulation checks the board and shows:
  - **"Display corrupted"**, with the bad rows highlighted;
  - **"Deleted from an empty board"**, when a delete returned although nothing
    was there to delete.
- **Waiting shown.** The page shows how many removals are currently waiting,
  so a correct blocking `deleteRow` visibly waits and is not mistaken for a
  freeze.

## Non-goals

- Server-side compilation, accounts, submission or grading.
- Editing anything other than `FlightBoard`.
- A `clear()` method: it is not part of the exercise.
- Arbitrary `deleteRow(n)` from the driver. The driver only ever calls
  `deleteRow(0)`. The parameter stays, to match the course material.

## Anti-goals (a failure even if it works)

- Students need to read the simulation code.
- A forbidden construct slips through.
- Student work is lost on reload, on a failed build or on a failed read.
- A student bug freezes the editor or needs a page reload to recover.
  This covers deadlocks, busy loops, println floods and crashes.
- A **correct** solution is ever reported as corrupted (a false alarm).
- Running the template doesn't show corruption within a few seconds of using
  Auto add + Auto remove.
- Any trace of the old project's namespace or code.

## Constraints

- Same toolchain, pinned versions and browser targets as the bridge:
  - teavm-javac (Wasm GC) for compiling in the browser;
  - the allowlist checker compiled by TeaVM to JS;
  - Chrome/Edge/Firefox required, Safari best-effort.
- First download ≤ 30 MB, and each rebuild ≤ 10 s.
- OpenJDK, TeaVM and font licence obligations are handled as in the bridge after
  its review fixes: licence texts are shipped in `licenses/`, and the JDK
  revision is recorded.

## Approaches

1. **Reuse the bridge architecture, copied into a new repo (chosen).**
   - The pieces: CodeMirror, a builder worker (teavm-javac plus the checker), a
     fresh simulation worker per build, and the page painting a canvas.
   - Already proven in the browser, including `wait`/`notify` across threads.
   - Copying rather than sharing a library keeps the two exercises independent.
     Each can change without breaking the other. Duplicated build scripts are
     an accepted cost.
2. **A shared multi-exercise app** (one site, several exercises).
   - Less duplication, but it couples the two repos and needs a design for
     choosing exercises that nobody asked for.
   - Rejected: YAGNI.
3. **CheerpJ or another runtime.**
   - Rejected for the same reasons as for the bridge: the licence/CDN dependency
     and a heavy download.

The user chose: student edits **only the high-level display class** ("A").

## What the student sees and edits

### Provided API (compiled, hidden; package `board`)

```java
public interface HighLevelDisplay {
    void addRow(String text) throws InterruptedException;
    void deleteRow(int row) throws InterruptedException;
}

public interface CharacterDisplay {      // the "hardware"
    int rows();                          // 20
    int cols();                          // 30
    void write(int row, int col, char c);
}
```

The student's class gets its display via a fixed field initialiser:
`private final CharacterDisplay display = Hardware.display();`.

- `Hardware.display()` is a provided static accessor that returns the board
  of the running simulation.
- This keeps the required public no-argument constructor.

### Template `FlightBoard.java` (package `board`; exact text is the builder's, constraints here)

The template is a fresh rewrite of the original `JDisplay2` behaviour:

- It keeps `String[] text = new String[100]` and `int usedRows`.
- `updateRow(row, str)` writes the characters and pads with spaces. It only
  touches the hardware when `row < display.rows()`.
- `flashRow(row, ms)` blanks and rewrites the row every 200 ms (70 ms blank,
  130 ms shown) for `ms` milliseconds, using `Thread.sleep`.
- `addRow`:
  - writes at `usedRows`;
  - flashes it for 1000 ms;
  - then increments `usedRows`. The long gap before the increment is what makes
    races visible.
- `deleteRow(row)`:
  - if `row < usedRows`, shifts the later rows up, decrements `usedRows` and
    blanks the freed row;
  - if a hidden row (index ≥ 20) scrolls into view, flashes it;
  - otherwise does nothing. This "otherwise" is the bug: it should wait.
- Comments in the template explain:
  - what the student must achieve (thread safety, plus waiting on empty);
  - which constructs are allowed.
- It uses only allowed constructs, and it **compiles and runs** as shipped.

## The simulation (hidden)

### Hardware board

- A 20 × 30 character grid owned by the simulation.
- `write` is thread-safe at the level of a single character, and nothing more.
  The hardware never hides student races.
- Writes outside the grid are ignored and counted. They are reported once, in
  the output, as "write outside the display at (r,c)".

### Driver

- Flight strings are generated, unique and ≤ 30 chars, such as `SK 1402  GOTHENBURG    12:05`.
  The flight number is unique per simulation run, so every row is distinguishable.
- **Add flight:**
  - starts a thread calling `addRow(next flight)`;
  - multiple clicks start multiple concurrent calls.
- **Remove first:** starts a thread calling `deleteRow(0)`.
- **Auto add:** a loop of `addRow` with random 200–1500 ms pauses.
  Turning the toggle off stops the loop after its current call.
- **Auto remove:** the same for `deleteRow(0)`, with random 500–2500 ms pauses.
  These are my numbers; tune them so the template visibly breaks within a few
  seconds.
- **Board full (user's choice "A").** The board holds at most 100 flights,
  matching the template's `new String[100]`. When adds started minus deletes
  returned reaches 100:
  - **Add flight** is greyed out;
  - **Auto add** pauses until something is removed.
  Students do **not** make `addRow` wait when full. The template comments
  mention the 100 limit.
- An exception from a student method prints `Board call failed: <exception>` and
  ends that call or loop. The simulation keeps running.
- The driver records, for every call, when it started and returned, and which
  flight it added.

### Checks (my call on the exact rules, tuned to avoid false alarms)

**1. "Deleted from an empty board".**
- Raised when a `deleteRow(0)` returns while the number of delete calls that
  have returned exceeds the number of add calls that have started.
- A correct blocking implementation can never trigger it.

**2. "Display corrupted".**
- Checked only when the board is **quiet**:
  - no add or delete call is in progress, waiting removals excepted;
  - this has held for ≥ 300 ms (so a flash never counts).
- When the board is quiet, the expected rows are the flights still present,
  oldest first, shown on the first 20 rows; the rest are blank.
  - "Flights still present" means: flights added, minus the earliest *k*, where
    *k* is the number of deletes that returned.
  - The deletes the student made are always FIFO from row 0.
  - Only adds whose calls **overlapped in time** may appear in either order.
- Each mismatched grid row is highlighted. The status reads "Display corrupted
  — row N shows '…', expected '…'" (first mismatch only).
  It stays until the next build or **Restart board**.

**False-alarm proof.** The builder must ship tests that run a reference correct
monitor implementation through:
- every button and toggle combination;
- a stress run.

These tests must show no corruption flag, while the template must get one.

### Frames and commands (same pattern as the bridge)

- **Frames:** the sim worker posts a frame every 40 ms. A frame holds:
  - the 20 row strings;
  - the in-progress add/delete counts;
  - the number of waiting removals;
  - the corrupted row indices;
  - the current flag messages.
- **Commands:** the page sends `add`, `remove`, `autoAdd on|off` and
  `autoRemove on|off`. There is no in-worker reset; see Restart board.

## Page

```
+------------------------------+-------------------------------------+
| FlightBoard.java (editor)    |  DEPARTURES                         |
|                              |  ┌───────────────────────────────┐  |
|                              |  │SK 1402  GOTHENBURG    12:05   │  |
|                              |  │LH 2210  FRANKFURT     12:20   │  |
|                              |  │   (20 × 30, yellow on dark)   │  |
|                              |  └───────────────────────────────┘  |
|                              | [Add flight] [Remove first]         |
|                              | [ ] Auto add   [ ] Auto remove      |
|                              | adding: 1  removing: 0  waiting: 2  |
+------------------------------+-------------------------------------+
| ✔ Built 14:02 — board restarted                         [Reset]   |
| output                                                             |
+--------------------------------------------------------------------+
```

- **Board.**
  - Drawn on a canvas: yellow monospace characters on a dark panel, with a
    faint cell grid.
  - Corrupted rows get a red background.
- **Font.** A free, bundled monospace webfont (my call). It is licensed OFL
  and its licence is shipped in `licenses/`.
- **Status line.** The same states as the bridge: preparing, building, built,
  not built, rejected, not responding, crashed. The corruption and
  "deleted from an empty board" flags also show here, and they take priority
  over "✔ Built".
- **Two controls (my call):**
  - **Restart board** keeps the code. It starts a fresh sim worker from the
    same compiled `app.wasm`, so the board is empty, flags are cleared and
    toggles are off. It is a new worker, not an in-worker command: student
    threads stuck in `wait()` can't be killed inside a worker, and they would
    write into the static `Hardware` board.
  - **Reset code** restores the template, after a confirm dialog. That means
    a rebuild, and so a fresh board.
- **Saved code.** It is stored under its own key, `flight-display.source`.
  If storage is blocked, the template is used and a notice is shown.
- **After each build** the toggles are switched off, because the board
  restarts empty.

## Lessons carried over from the bridge (all required)

- **Builds.**
  - A newest-request-only build queue.
  - Stale results are dropped.
  - The source file must be named `FlightBoard.java`, with no package
    directory.
- **Workers.** A fresh sim worker per build, with the old one terminated.
  The watchdog runs for 3 s after the first frame, not from worker creation.
- **Output.**
  - putchar output is UTF-16 code units, decoded with `String.fromCharCode`.
  - Output is batched per animation frame and capped at 100 000 chars.
- **Crash reporting.** A Wasm trap (such as a stack overflow) or any worker
  error is shown as "Simulation crashed", never as "✔ Built".
- **Checker structure checks** (from the bridge review):
  - the student class implements the interface;
  - it has a public no-arg constructor;
  - it is not abstract.
- **String concatenation.** Indy string concat is allowed only via the
  bootstrap rule.
- **Saving.** Save on every change, and on `pagehide`.
- **No copy and paste.** The editor blocks copy, cut, paste and drag-and-drop,
  and shows "Copy and paste are disabled in the editor." (bridge commit after
  `798fbbb`). It is a deterrent only: devtools can get around it.
- **Error handling.** A CDN/editor load failure shows a message, not a silent
  hang.

## Repo layout (my call)

`/home/cesar/fccpd/flight-display/flight-display-teavm`, its own git repo,
with `main` as the branch. It mirrors the bridge:

- `sim/` (package `board`, plus `board.sim` for the hidden parts);
- `checker/`;
- `web/`;
- `vendor/`;
- `scripts/`;
- `tests/e2e/`;
- `.github/workflows/pages.yml`.

Vendored teavm-javac binaries and build scripts are copied from the bridge repo
**after** its review-fix commit, which is in progress on 2026-12-10. That commit
adds `licenses/`, the recorded JDK revision, crash reporting, the checker
structure checks and save-on-change. Implementation of this project starts only
once that commit exists, and copies the bridge's versions of those pieces
rather than writing its own.

## Testing

- **JVM unit tests** for the simulation:
  - the driver accounting;
  - both checks, including the false-alarm proof described above;
  - the frame encoding.
- **Checker unit tests**, adapted to the new class and interface names.
- **Playwright e2e tests:**
  - the template builds;
  - Auto add + Auto remove with the template gives "Display corrupted";
  - a reference correct solution gives no flag over a ~10 s run;
  - Remove first on an empty board shows "waiting: 1" with the correct
    solution, and "Deleted from an empty board" with the template;
  - Auto add alone with a correct solution stops at 100 flights, with no
    exception and no flag (this can be a JVM test with short pauses);
  - copy/paste is blocked;
  - a forbidden import is rejected;
  - a compile error is shown;
  - the source persists across a reload;
  - a busy loop is reported as "not responding";
  - the base path works.

## Left to the builder

- The exact template text, flight-string generator and pause ranges.
- The canvas layout details, and the choice of monospace font (OFL).
- The README content.
