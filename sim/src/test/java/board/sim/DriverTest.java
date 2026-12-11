package board.sim;

import static org.junit.jupiter.api.Assertions.*;

import board.FlightBoard;
import board.Hardware;
import board.HighLevelDisplay;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class DriverTest {

    static final int[] FAST = {0, 30};

    final Grid grid = new Grid();
    final Ledger ledger = new Ledger();
    final ByteArrayOutputStream out = new ByteArrayOutputStream();

    Driver driver(HighLevelDisplay board) {
        return new Driver(board, grid, ledger, new Flights(7), FAST, FAST, new PrintStream(out, true));
    }

    /** Checks the board every 50 ms until the ledger has been quiet long enough to compare (max 60 s). */
    void settle() throws InterruptedException {
        long deadline = System.currentTimeMillis() + 60_000;
        while (System.currentTimeMillis() < deadline) {
            long now = Driver.now();
            if (ledger.quiet(now)) {
                ledger.check(grid.snapshot(), now);
                return;
            }
            Thread.sleep(50);
        }
        fail("board never became quiet; adding=" + ledger.adding() + " removing=" + ledger.removing());
    }

    void watchFor(long ms) throws InterruptedException {
        long end = System.currentTimeMillis() + ms;
        while (System.currentTimeMillis() < end) {
            ledger.check(grid.snapshot(), Driver.now());
            Thread.sleep(50);
        }
    }

    boolean corrupted() {
        return ledger.flags().stream().anyMatch(f -> f.startsWith("Display corrupted"));
    }

    @Test
    void correctBoardWithBothAutosIsNeverFlagged() throws Exception {
        Hardware.install(grid);
        Driver d = driver(new CorrectBoard());
        d.setAutoAdd(true);
        d.setAutoRemove(true);
        watchFor(8000);
        d.setAutoAdd(false);
        d.setAutoRemove(false);
        settle();
        assertEquals("[]", ledger.flags().toString(), out.toString());
    }

    @Test
    void correctBoardUnderBurstsIsNeverFlagged() throws Exception {
        Hardware.install(grid);
        Driver d = driver(new CorrectBoard());
        d.setAutoAdd(true);
        d.setAutoRemove(true);
        for (int i = 0; i < 10; i++) {
            d.add();
            d.remove();
        }
        watchFor(3000);
        d.setAutoAdd(false);
        d.setAutoRemove(false);
        settle();
        assertEquals("[]", ledger.flags().toString(), out.toString());
    }

    @Test
    void correctBoardRemoveOnEmptyWaits() throws Exception {
        Hardware.install(grid);
        Driver d = driver(new CorrectBoard());
        d.remove();
        Thread.sleep(300);
        assertEquals(1, ledger.waiting());
        assertTrue(ledger.flags().isEmpty());
        d.add();
        Thread.sleep(200);
        settle();
        assertEquals(0, ledger.waiting());
        assertEquals(0, ledger.removing());
        assertTrue(ledger.flags().isEmpty(), ledger.flags().toString());
    }

    @Test
    void templateGetsCorruptedWithBothAutos() throws Exception {
        Hardware.install(grid);
        Driver d = driver(new FlightBoard());
        for (int round = 0; round < 3 && !corrupted(); round++) {
            d.setAutoAdd(true);
            d.setAutoRemove(true);
            watchFor(4000);
            d.setAutoAdd(false);
            d.setAutoRemove(false);
            settle();
        }
        assertTrue(corrupted(), ledger.flags().toString());
    }

    @Test
    void templateRemoveOnEmptyIsFlagged() throws Exception {
        Hardware.install(grid);
        Driver d = driver(new FlightBoard());
        d.remove();
        Thread.sleep(300);
        assertEquals("[" + Ledger.DELETED_FROM_EMPTY + "]", ledger.flags().toString());
    }

    /** Correct and without flashing, so filling it is fast. */
    static final class NoFlashBoard implements HighLevelDisplay {
        private final board.CharacterDisplay display = Hardware.display();
        private final String[] text = new String[100];
        private int used;

        @Override
        public synchronized void addRow(String s) {
            text[used] = s;
            if (used < display.rows()) for (int i = 0; i < s.length(); i++) display.write(used, i, s.charAt(i));
            used++;
            notifyAll();
        }

        @Override
        public synchronized void deleteRow(int row) throws InterruptedException {
            while (used == 0) wait();
            throw new UnsupportedOperationException("not needed by the test");
        }
    }

    @Test
    void fullBoardStopsAddingWithoutFlags() throws Exception {
        Hardware.install(grid);
        Driver d = driver(new NoFlashBoard());
        for (int i = 0; i < 120; i++) d.add();
        d.setAutoAdd(true);
        Thread.sleep(2000);
        d.setAutoAdd(false);
        settle();
        assertEquals(100, ledger.present());
        assertFalse(out.toString().contains("Board call failed"), out.toString());
        assertTrue(ledger.flags().isEmpty(), ledger.flags().toString());
    }

    @Test
    void togglingAutoAddQuicklyRunsOneLoop() throws Exception {
        AtomicInteger running = new AtomicInteger();
        AtomicInteger max = new AtomicInteger();
        HighLevelDisplay counting = new HighLevelDisplay() {
            @Override
            public void addRow(String text) throws InterruptedException {
                max.accumulateAndGet(running.incrementAndGet(), Math::max);
                Thread.sleep(20);
                running.decrementAndGet();
            }

            @Override
            public void deleteRow(int row) {}
        };
        Driver d = driver(counting);
        for (int i = 0; i < 20; i++) {
            d.setAutoAdd(true);
            Thread.sleep(5);
            d.setAutoAdd(false);
            Thread.sleep(5);
        }
        d.setAutoAdd(true);
        Thread.sleep(1000);
        d.setAutoAdd(false);
        assertEquals(1, max.get());
    }

    @Test
    void exceptionIsReportedAndPausesChecks() throws Exception {
        HighLevelDisplay broken = new HighLevelDisplay() {
            @Override
            public void addRow(String text) {
                throw new RuntimeException("boom");
            }

            @Override
            public void deleteRow(int row) {}
        };
        driver(broken).add();
        Thread.sleep(300);
        String text = out.toString();
        assertTrue(text.contains("Board call failed: java.lang.RuntimeException: boom"), text);
        assertTrue(text.contains("Checks paused until the board restarts."), text);
        assertTrue(ledger.suspended());
        assertEquals(0, ledger.adding());
    }
}
