package board.sim;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Set;
import org.junit.jupiter.api.Test;

class FrameTest {

    @Test
    void encodesCountersFlagsAndRows() {
        Ledger l = new Ledger();
        l.deleteStarted(0);
        Grid g = new Grid();
        g.write(0, 0, 'S');
        g.write(0, 1, 'K');
        String[] lines = Frame.encode(l, g, Set.of(3), false).split("\n", -1);
        assertEquals("0|1|1|0|3|", lines[0]);
        assertEquals(21, lines.length);
        assertTrue(lines[1].startsWith("SK"));
    }

    @Test
    void encodesFlagsWithTabsAndFull() {
        Ledger l = new Ledger();
        l.deleteReturned(l.deleteStarted(0), 1);
        String head = Frame.encode(l, new Grid(), Set.of(1, 4), true).split("\n", -1)[0];
        assertEquals("0|0|0|1|1,4|Deleted from an empty board", head);
    }
}
