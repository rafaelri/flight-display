"""The real page: editor, builds, simulation worker, board, output and storage."""
import re
import time
from pathlib import Path

import pytest

TEMPLATE_HEADER = "implements HighLevelDisplay {"
FIXTURES = Path(__file__).parent / "fixtures"
CORRECT = (FIXTURES / "FlightBoardCorrect.java").read_text()
NO_FLASH = (FIXTURES / "FlightBoardNoFlash.java").read_text()
DISPLAY_LOCK = (FIXTURES / "FlightBoardDisplayLock.java").read_text()


def open_page(page, site_url):
    page.goto(site_url + "/")
    page.wait_for_function("window.__editor !== undefined", timeout=60_000)


def status(page):
    return page.inner_text("#status")


def wait_status(page, pattern, timeout=60):
    deadline = time.time() + timeout
    while time.time() < deadline:
        s = status(page)
        if re.search(pattern, s):
            return s
        time.sleep(0.2)
    raise AssertionError(f"status never matched {pattern!r}; last: {status(page)!r}\noutput: {output(page)[:2000]}")


def output(page):
    return page.inner_text("#output")


def template(page):
    return page.evaluate("window.__template")


def set_source(page, text):
    page.evaluate("t => window.__editor.setText(t)", text)


def rebuild(page, text, timeout=60_000):
    """Sets the editor text and waits until the build for it has been applied."""
    before = page.evaluate("window.__results || 0")
    set_source(page, text)
    page.wait_for_function(f"(window.__results || 0) > {before}", timeout=timeout)
    return status(page)


def with_member(page, member):
    return template(page).replace(TEMPLATE_HEADER, TEMPLATE_HEADER + "\n    " + member + "\n")


def wait_built(page):
    page.wait_for_function("(window.__results || 0) > 0", timeout=60_000)
    wait_status(page, "^✔ Built", 5)


def frame(page):
    return page.evaluate("window.__lastFrame")


def wait_frame(page, predicate_js, timeout=10_000):
    page.wait_for_function(f"(f => {predicate_js})(window.__lastFrame)", timeout=timeout)


def autos(page, on):
    for box in ("#auto-add", "#auto-remove"):
        if page.is_checked(box) != on:
            page.click(box)


# ---------- the board ----------

def test_template_builds_and_add_shows_flight(page, site_url):
    open_page(page, site_url)
    wait_built(page)
    page.click("#add")
    wait_frame(page, "f.rows[0].trim() !== ''", 3_000)
    assert page.errors == []


def test_template_corrupts_with_both_autos_and_rows_turn_red(page, site_url):
    open_page(page, site_url)
    wait_built(page)
    autos(page, True)
    wait_status(page, "Display corrupted", 30)
    rows = frame(page)["corrupt"]
    assert rows
    autos(page, False)
    # background of the last column (flights are at most 29 characters, so it is never a glyph)
    r, g = page.evaluate("""row => {
        const ctx = document.querySelector('#board').getContext('2d');
        const d = ctx.getImageData(30 + 29 * 22 + 11, 80 + row * 30 + 15, 1, 1).data;
        return [d[0], d[1]];
    }""", rows[0])
    assert r > 150 and g < 100, (r, g)


def test_template_remove_on_empty_is_flagged(page, site_url):
    open_page(page, site_url)
    wait_built(page)
    page.click("#remove")
    wait_status(page, "Deleted from an empty board", 5)
    assert "Deleted from an empty board" in output(page)


def test_correct_solution_is_not_flagged(page, site_url):
    open_page(page, site_url)
    wait_built(page)
    assert rebuild(page, CORRECT).startswith("✔ Built"), output(page)
    autos(page, True)
    time.sleep(10)
    autos(page, False)
    time.sleep(3)
    assert frame(page)["flags"] == []
    assert status(page).startswith("✔ Built")


def test_locking_on_the_display_keeps_the_board_running(page, site_url):
    open_page(page, site_url)
    wait_built(page)
    assert rebuild(page, DISPLAY_LOCK).startswith("✔ Built"), output(page)
    page.click("#remove")
    page.click("#add")
    page.click("#add")
    time.sleep(5)
    assert status(page).startswith("✔ Built"), status(page) + "\n" + output(page)
    wait_frame(page, "f.adding === 0 && f.removing === 0 && f.rows[0].trim() !== ''", 10_000)
    assert frame(page)["flags"] == []


def test_constructor_exception_is_reported_as_crash(page, site_url):
    open_page(page, site_url)
    wait_built(page)
    src = with_member(page, 'public FlightBoard() { throw new IllegalStateException("no board"); }')
    assert rebuild(page, src).startswith("✔ Built"), output(page)
    wait_status(page, "^✘ Simulation crashed — .*no board", 10)
    assert "Program stopped" in output(page)


def test_correct_remove_on_empty_waits(page, site_url):
    open_page(page, site_url)
    wait_built(page)
    rebuild(page, CORRECT)
    page.click("#remove")
    page.wait_for_function("document.querySelector('#counters').innerText.includes('waiting: 1')", timeout=3_000)
    page.click("#add")
    page.wait_for_function("document.querySelector('#counters').innerText.includes('waiting: 0')"
                           " && document.querySelector('#counters').innerText.includes('removing: 0')", timeout=5_000)
    time.sleep(0.5)
    assert frame(page)["flags"] == []


def test_waiting_removal_does_not_survive_restart(page, site_url):
    open_page(page, site_url)
    wait_built(page)
    rebuild(page, CORRECT)
    page.click("#remove")
    page.wait_for_function("document.querySelector('#counters').innerText.includes('waiting: 1')", timeout=3_000)
    page.click("#restart")
    wait_frame(page, "f.waiting === 0 && f.removing === 0", 10_000)
    page.click("#add")
    wait_frame(page, "f.adding === 0 && f.rows[0].trim() !== ''", 5_000)
    time.sleep(0.5)
    assert frame(page)["rows"][0].strip() != ""  # no removal from the old board consumed it


def test_restart_keeps_code_and_clears_flags(page, site_url):
    open_page(page, site_url)
    wait_built(page)
    before = page.evaluate("window.__editor.getText()")
    page.click("#remove")
    wait_status(page, "Deleted from an empty board", 5)
    page.click("#restart")
    wait_status(page, "^✔ Board restarted", 5)
    wait_frame(page, "f.flags.length === 0", 10_000)
    assert page.evaluate("window.__editor.getText()") == before


def test_add_button_disabled_when_full(page, site_url):
    open_page(page, site_url)
    wait_built(page)
    assert rebuild(page, NO_FLASH).startswith("✔ Built"), output(page)
    wait_frame(page, "true", 10_000)
    page.evaluate("for (let i = 0; i < 105; i++) document.querySelector('#add').click()")
    wait_frame(page, "f.full === true", 10_000)
    page.wait_for_function("document.querySelector('#add').disabled", timeout=2_000)
    assert frame(page)["flags"] == []


# ---------- builds and rules ----------

def test_compile_error_keeps_previous(page, site_url):
    open_page(page, site_url)
    wait_built(page)
    rebuild(page, with_member(page, "int x"))
    wait_status(page, "^✘ Not built — previous version still running$", 5)
    assert "Line " in output(page)


@pytest.mark.parametrize("member, expected", [
    # not in TeaVM's class library at all: javac rejects it, naming the class
    ("java.util.concurrent.Semaphore s;", "Semaphore"),
    # compiles, so the checker rejects it
    ("java.util.ArrayList<Integer> list = new java.util.ArrayList<>();", "Not allowed: java.util.ArrayList"),
    ("void q() { System.exit(0); }", "Not allowed: java.lang.System.exit"),
    ("void q() { Hardware.install(null); }", "Not allowed: board.Hardware.install"),
])
def test_forbidden_is_rejected(page, site_url, member, expected):
    open_page(page, site_url)
    wait_built(page)
    assert rebuild(page, with_member(page, member)).startswith("✘ Not built")
    assert expected in output(page)


def test_constructor_with_arguments_is_rejected(page, site_url):
    open_page(page, site_url)
    wait_built(page)
    assert rebuild(page, with_member(page, "public FlightBoard(int x) {}")).startswith("✘ Not built")
    assert "needs a public constructor with no arguments" in output(page)


def test_busy_loop_does_not_freeze_editor(page, site_url):
    open_page(page, site_url)
    wait_built(page)
    rebuild(page, with_member(page, "public FlightBoard() { while (true) { } }"))
    wait_status(page, "^Simulation not responding — busy loop or deadlock\\?$", 20)
    start = time.time()
    page.evaluate("window.__editor.setText(window.__template)")
    assert time.time() - start < 1.0


def test_crash_in_board_call_is_reported(page, site_url):
    open_page(page, site_url)
    wait_built(page)
    src = template(page).replace(
        "public void addRow(String str) throws InterruptedException {\n",
        "public void addRow(String str) throws InterruptedException {\n        addRow(str);\n", 1)
    assert "addRow(str);" in src
    assert rebuild(page, src).startswith("✔ Built")
    page.click("#add")
    wait_status(page, "^✘ Simulation crashed", 30)
    assert "Program stopped" in output(page)


def test_only_latest_edit_is_applied(page, site_url):
    open_page(page, site_url)
    wait_built(page)
    for marker in ("FIRST", "SECOND", "THIRD"):
        set_source(page, with_member(page, f'public FlightBoard() {{ System.out.println("marker {marker}"); }}'))
        time.sleep(0.3)
    wait_built(page)
    page.wait_for_function("document.querySelector('#output').innerText.includes('marker')", timeout=10_000)
    time.sleep(1)
    assert "marker THIRD" in output(page)
    assert "marker FIRST" not in output(page) and "marker SECOND" not in output(page)


def test_println_flood_is_capped(page, site_url):
    open_page(page, site_url)
    wait_built(page)
    src = with_member(page, 'public FlightBoard() { while (true) System.out.println("flood flood flood"); }')
    assert rebuild(page, src).startswith("✔ Built"), output(page)
    page.wait_for_function("document.querySelector('#output').innerText.includes('flood')", timeout=15_000)
    time.sleep(4)
    assert len(output(page)) <= 100_000
    start = time.time()
    assert page.evaluate("1 + 1") == 2
    assert time.time() - start < 1.0


def test_non_ascii_output(page, site_url):
    open_page(page, site_url)
    wait_built(page)
    rebuild(page, with_member(page, 'public FlightBoard() { System.out.println("painel de partidas — atenção"); }'))
    page.wait_for_function("document.querySelector('#output').innerText.includes('painel')", timeout=30_000)
    assert "painel de partidas — atenção" in output(page)


# ---------- storage ----------

def test_reload_restores_code(page, site_url):
    open_page(page, site_url)
    src = with_member(page, "int restoredMarker = 42;")
    set_source(page, src)
    time.sleep(2.5)
    page.reload()
    page.wait_for_function("window.__editor !== undefined", timeout=60_000)
    assert page.evaluate("window.__editor.getText()") == src


def test_edit_survives_immediate_reload(page, site_url):
    open_page(page, site_url)
    src = with_member(page, "int quickMarker = 7;")
    set_source(page, src)
    page.reload()
    page.wait_for_function("window.__editor !== undefined", timeout=60_000)
    assert page.evaluate("window.__editor.getText()") == src


def test_storage_blocked(context, site_url):
    context.add_init_script("""Object.defineProperty(window, 'localStorage', {
        get() { throw new DOMException('blocked', 'SecurityError'); } });""")
    page = context.new_page()
    errors = []
    page.on("pageerror", lambda e: errors.append(str(e)))
    open_page(page, site_url)
    assert page.inner_text("#notice") == "Your browser is blocking storage — your work will not be saved"
    assert page.evaluate("window.__editor.getText()") == page.evaluate("window.__template")
    wait_built(page)
    assert errors == []


# ---------- site ----------

def test_resources_are_versioned(context, site_url):
    urls = []
    context.on("request", lambda r: urls.append(r.url))
    page = context.new_page()
    open_page(page, site_url)
    wait_built(page)
    ours = [u for u in urls if u.startswith(site_url) and re.search(
        r"(sim\.jar|checker\.js|/teavm/|-worker\.js|FlightBoard\.java|app\.js)", u)]
    assert ours, urls
    unversioned = [u for u in ours if "?v=" not in u]
    assert unversioned == []


@pytest.mark.parametrize("name, needle", [
    ("TeaVM-Apache-2.0.txt", "Apache License"),
    ("OpenJDK-LICENSE.txt", "GNU General Public License"),
    ("OpenJDK-ASSEMBLY_EXCEPTION.txt", "OPENJDK ASSEMBLY EXCEPTION"),
    ("JetBrainsMono-OFL.txt", "SIL Open Font License"),
])
def test_licenses_are_served(page, site_url, name, needle):
    response = page.goto(f"{site_url}/licenses/{name}")
    assert response.ok
    assert needle in page.content()


def test_footer_links_licenses(page, site_url):
    open_page(page, site_url)
    page.click("footer a[href='licenses/']")
    page.wait_for_load_state()
    assert "JetBrains Mono" in page.content()


# ---------- no copy/paste ----------

CLIPBOARD_JS = """([type, text]) => {
  const target = document.querySelector('#editor .cm-content');
  const data = new DataTransfer();
  if (text) data.setData('text/plain', text);
  const ev = type === 'drop'
    ? new DragEvent('drop', {dataTransfer: data, bubbles: true, cancelable: true})
    : new ClipboardEvent(type, {clipboardData: data, bubbles: true, cancelable: true});
  target.focus();
  if (type === 'copy' || type === 'cut') {
    const r = document.createRange();
    r.selectNodeContents(target);
    getSelection().removeAllRanges();
    getSelection().addRange(r);
  }
  target.dispatchEvent(ev);
  return {prevented: ev.defaultPrevented, copied: data.getData('text/plain')};
}"""


@pytest.mark.parametrize("kind", ["paste", "drop"])
def test_pasting_into_the_editor_is_blocked(page, site_url, kind):
    open_page(page, site_url)
    before = page.evaluate("window.__editor.getText()")
    result = page.evaluate(CLIPBOARD_JS, [kind, "class Pasted {}"])
    assert result["prevented"]
    assert page.evaluate("window.__editor.getText()") == before
    assert "Copy and paste are disabled" in page.inner_text("#notice")


@pytest.mark.parametrize("kind", ["copy", "cut"])
def test_copying_from_the_editor_is_blocked(page, site_url, kind):
    open_page(page, site_url)
    before = page.evaluate("window.__editor.getText()")
    result = page.evaluate(CLIPBOARD_JS, [kind, ""])
    assert result["prevented"]
    assert result["copied"] == ""
    assert page.evaluate("window.__editor.getText()") == before
