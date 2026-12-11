package board.sim;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * Bookkeeping of every call the driver makes into the student's board, and the two checks built on it.
 * Times are passed in (milliseconds), so the checks can be tested without sleeping.
 */
public final class Ledger {

    public static final int CAPACITY = 100;
    public static final int QUIET_MS = 300;
    public static final String DELETED_FROM_EMPTY = "Deleted from an empty board";

    private static final class Add {
        final String flight;
        final long start;
        long end = -1;

        Add(String flight, long start) {
            this.flight = flight;
            this.start = start;
        }
    }

    private final List<Add> adds = new ArrayList<>();
    private final Set<Integer> deletesRunning = new HashSet<>();
    private int nextDeleteId;
    private int addsReturned;
    private int deletesReturned;
    private boolean suspended;
    private long quietSince = 0;
    private final Set<String> flags = new LinkedHashSet<>();
    private final Set<Integer> corrupt = new TreeSet<>();

    public synchronized int addStarted(String flight, long nowMs) {
        adds.add(new Add(flight, nowMs));
        changed(nowMs);
        return adds.size() - 1;
    }

    public synchronized void addReturned(int id, long nowMs) {
        adds.get(id).end = nowMs;
        addsReturned++;
        changed(nowMs);
    }

    public synchronized int deleteStarted(long nowMs) {
        int id = nextDeleteId++;
        deletesRunning.add(id);
        changed(nowMs);
        return id;
    }

    public synchronized void deleteReturned(int id, long nowMs) {
        deletesRunning.remove(id);
        deletesReturned++;
        if (!suspended && deletesReturned > adds.size()) flags.add(DELETED_FROM_EMPTY);
        changed(nowMs);
    }

    /** A call threw: from now on nobody knows what the board should show, so the checks stop. */
    public synchronized void callFailed(String exception) {
        suspended = true;
    }

    public synchronized boolean suspended() {
        return suspended;
    }

    /** Flights the board holds or is about to hold: adds started minus deletes returned. */
    public synchronized int present() {
        return adds.size() - deletesReturned;
    }

    public synchronized boolean full() {
        return present() >= CAPACITY;
    }

    public synchronized int adding() {
        return adds.size() - addsReturned;
    }

    public synchronized int removing() {
        return deletesRunning.size();
    }

    /** Removals that are (or should be) waiting because there is nothing left to remove for them. */
    public synchronized int waiting() {
        int shown = addsReturned - deletesReturned;
        return shown <= 0 ? removing() : Math.max(0, removing() - shown);
    }

    public synchronized boolean quiet(long nowMs) {
        return quietSince >= 0 && nowMs - quietSince >= QUIET_MS;
    }

    public synchronized List<String> flags() {
        return new ArrayList<>(flags);
    }

    /**
     * Compares the board with what it should show, once it has been quiet for 300 ms. Returns every
     * row found wrong so far (they stay marked); adds a "Display corrupted" flag the first time.
     */
    public synchronized Set<Integer> check(String[] rows, long nowMs) {
        if (suspended || !quiet(nowMs)) return new TreeSet<>(corrupt);
        List<Set<String>> positions = expectedPositions();
        Set<String> used = new HashSet<>();
        String firstProblem = null;
        for (int r = 0; r < rows.length; r++) {
            String shown = stripTrailing(rows[r]);
            String expected;
            boolean ok;
            if (r < positions.size()) {
                Set<String> allowed = positions.get(r);
                ok = allowed.contains(shown) && used.add(shown);
                expected = firstUnused(allowed, used);
                if (ok) expected = shown;
            } else {
                ok = shown.isEmpty();
                expected = "";
            }
            if (!ok) {
                corrupt.add(r);
                if (firstProblem == null) {
                    firstProblem = "Display corrupted — row " + r + " shows '" + shown + "', expected '" + expected + "'";
                }
            }
        }
        if (firstProblem != null && flags.stream().noneMatch(f -> f.startsWith("Display corrupted"))) {
            flags.add(firstProblem);
        }
        return new TreeSet<>(corrupt);
    }

    private void changed(long nowMs) {
        boolean calm = adding() == 0 && removing() == waiting();
        if (!calm) {
            quietSince = -1;
        } else if (quietSince < 0) {
            quietSince = nowMs;
        }
    }

    /**
     * One entry per flight still on the board, oldest first; each entry is the set of flights that may
     * appear there. Adds whose calls overlapped in time form a group whose members may appear in any
     * order; deletes remove from the front, so a partly deleted group leaves "any of its members".
     */
    private List<Set<String>> expectedPositions() {
        List<List<String>> groups = new ArrayList<>();
        long groupEnd = Long.MIN_VALUE;
        for (Add a : adds) {
            if (groups.isEmpty() || a.start > groupEnd) {
                groups.add(new ArrayList<>());
                groupEnd = a.end;
            } else {
                groupEnd = Math.max(groupEnd, a.end);
            }
            groups.get(groups.size() - 1).add(a.flight);
        }
        int toDrop = deletesReturned;
        List<Set<String>> positions = new ArrayList<>();
        for (List<String> g : groups) {
            if (toDrop >= g.size()) {
                toDrop -= g.size();
                continue;
            }
            Set<String> members = new LinkedHashSet<>(g);
            for (int i = toDrop; i < g.size(); i++) positions.add(members);
            toDrop = 0;
        }
        return positions;
    }

    private static String firstUnused(Set<String> allowed, Set<String> used) {
        for (String s : allowed) if (!used.contains(s)) return s;
        return "";
    }

    private static String stripTrailing(String s) {
        int end = s.length();
        while (end > 0 && s.charAt(end - 1) == ' ') end--;
        return s.substring(0, end);
    }
}
