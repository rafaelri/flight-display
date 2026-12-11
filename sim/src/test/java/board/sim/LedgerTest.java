package board.sim;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class LedgerTest {

    /** The board as the grid would show it: the given texts on the first rows, padded to 30, rest blank. */
    static String[] rowsOf(String... texts) {
        String[] rows = new String[20];
        for (int i = 0; i < 20; i++) {
            String t = i < texts.length ? texts[i] : "";
            rows[i] = t + " ".repeat(30 - t.length());
        }
        return rows;
    }

    @Test
    void sequentialAddsAndDeletesMatch() {
        Ledger l = new Ledger();
        l.addReturned(l.addStarted("SK 1", 0), 10);
        l.addReturned(l.addStarted("LH 2", 20), 30);
        l.deleteReturned(l.deleteStarted(40), 50);
        assertTrue(l.check(rowsOf("LH 2"), 400).isEmpty());
        assertTrue(l.flags().isEmpty());
    }

    @Test
    void notCheckedUntilQuietFor300ms() {
        Ledger l = new Ledger();
        l.addReturned(l.addStarted("SK 1", 0), 100);
        assertTrue(l.check(rowsOf(), 300).isEmpty());
        assertTrue(l.flags().isEmpty());
        assertEquals(Set.of(0), l.check(rowsOf(), 400));
        assertEquals(List.of("Display corrupted — row 0 shows '', expected 'SK 1'"), l.flags());
    }

    @Test
    void overlappingAddsMayAppearInEitherOrder() {
        Ledger l = new Ledger();
        int a = l.addStarted("A", 0), b = l.addStarted("B", 5);
        l.addReturned(a, 100);
        l.addReturned(b, 110);
        assertTrue(l.check(rowsOf("B", "A"), 500).isEmpty());
    }

    @Test
    void deleteOfOverlappingGroupAcceptsEitherSurvivor() {
        Ledger l = new Ledger();
        int a = l.addStarted("A", 0), b = l.addStarted("B", 5);
        l.addReturned(a, 100);
        l.addReturned(b, 110);
        l.deleteReturned(l.deleteStarted(120), 130);
        assertTrue(l.check(rowsOf("A"), 500).isEmpty());
    }

    @Test
    void duplicatedRowIsCorrupt() {
        Ledger l = new Ledger();
        int a = l.addStarted("A", 0), b = l.addStarted("B", 5);
        l.addReturned(a, 100);
        l.addReturned(b, 110);
        assertEquals(Set.of(1), l.check(rowsOf("A", "A"), 500));
    }

    @Test
    void sequentialAddsInWrongOrderAreCorrupt() {
        Ledger l = new Ledger();
        l.addReturned(l.addStarted("A", 0), 10);
        l.addReturned(l.addStarted("B", 20), 30);
        assertEquals(Set.of(0, 1), l.check(rowsOf("B", "A"), 500));
    }

    @Test
    void deleteReturningOnEmptyBoardIsFlagged() {
        Ledger l = new Ledger();
        l.deleteReturned(l.deleteStarted(0), 1);
        assertEquals(List.of("Deleted from an empty board"), l.flags());
    }

    @Test
    void blockedDeleteCountsAsWaitingAndBoardStaysQuiet() {
        Ledger l = new Ledger();
        l.deleteStarted(0);
        assertEquals(1, l.waiting());
        assertTrue(l.quiet(400));
    }

    @Test
    void deleteRunningWhileRowsExistIsNotQuiet() {
        Ledger l = new Ledger();
        l.addReturned(l.addStarted("A", 0), 10);
        l.deleteStarted(20);
        assertEquals(0, l.waiting());
        assertFalse(l.quiet(1000));
    }

    @Test
    void failedCallPausesChecks() {
        Ledger l = new Ledger();
        l.addReturned(l.addStarted("A", 0), 10);
        l.callFailed("java.lang.RuntimeException: x");
        assertTrue(l.check(rowsOf(), 1000).isEmpty());
        assertTrue(l.flags().isEmpty());
    }

    @Test
    void fullAtOneHundred() {
        Ledger l = new Ledger();
        for (int i = 0; i < 100; i++) l.addStarted("F" + i, i);
        assertTrue(l.full());
        assertEquals(100, l.present());
    }

    @Test
    void corruptRowsStick() {
        Ledger l = new Ledger();
        l.addReturned(l.addStarted("A", 0), 10);
        l.check(rowsOf("X"), 400);
        assertEquals(Set.of(0), l.check(rowsOf("A"), 800));
    }

    @Test
    void onlyVisibleRowsAreCompared() {
        Ledger l = new Ledger();
        for (int i = 0; i < 25; i++) l.addReturned(l.addStarted("F" + i, i * 10), i * 10 + 5);
        String[] first20 = new String[20];
        for (int i = 0; i < 20; i++) first20[i] = "F" + i;
        assertTrue(l.check(rowsOf(first20), 1000).isEmpty());
    }

    @Test
    void failedDeleteIsNotReportedAsEmptyDelete() {
        Ledger l = new Ledger();
        int id = l.deleteStarted(0);
        l.callFailed("java.lang.RuntimeException: x");
        l.deleteReturned(id, 1);
        assertTrue(l.flags().isEmpty());
    }
}
