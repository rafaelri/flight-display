package board.sim;

import static org.junit.jupiter.api.Assertions.*;

import board.Hardware;
import org.junit.jupiter.api.Test;

class GridTest {

    @Test
    void startsBlank() {
        assertEquals(" ".repeat(30), new Grid().snapshot()[19]);
        assertEquals(20, new Grid().snapshot().length);
    }

    @Test
    void writesCharacters() {
        Grid g = new Grid();
        g.write(0, 2, 'S');
        assertEquals("  S" + " ".repeat(27), g.snapshot()[0]);
    }

    @Test
    void outOfRangeAndControlCharacters() {
        Grid g = new Grid();
        g.write(25, 40, 'x');
        g.write(-1, 0, 'x');
        g.write(1, 0, '\n');
        assertEquals('?', g.snapshot()[1].charAt(0));
        assertEquals("write outside the display at (25,40)", g.takeOutOfRangeWarning());
        assertNull(g.takeOutOfRangeWarning());
    }

    @Test
    void hardwareReturnsInstalledDisplay() {
        Grid g = new Grid();
        Hardware.install(g);
        assertSame(g, Hardware.display());
    }

    /** Students may lock on the display they were given; that must never block the simulator's frames. */
    @Test
    void snapshotDoesNotUseTheDisplaysMonitor() throws Exception {
        Grid g = new Grid();
        Thread holder = new Thread(() -> {
            synchronized (g) {
                try {
                    Thread.sleep(2000);
                } catch (InterruptedException e) {
                    // test over
                }
            }
        });
        holder.start();
        Thread.sleep(100);
        long t = System.currentTimeMillis();
        g.snapshot();
        g.write(0, 0, 'x');
        g.takeOutOfRangeWarning();
        assertTrue(System.currentTimeMillis() - t < 500, "blocked on the display's monitor");
        holder.interrupt();
    }
}
