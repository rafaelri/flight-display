package board.sim;

import board.HighLevelDisplay;
import java.io.PrintStream;
import java.util.Random;

/**
 * Calls the student's board the way an airport would: one-off adds and removals on fresh threads,
 * and two automatic loops. Every call is recorded in the ledger.
 */
public final class Driver {

    public static final int[] ADD_PAUSE_MS = {200, 1500};
    public static final int[] REMOVE_PAUSE_MS = {500, 2500};
    private static final int FULL_POLL_MS = 100;

    private final HighLevelDisplay board;
    private final Ledger ledger;
    private final Flights flights;
    private final int[] addPause;
    private final int[] removePause;
    private final PrintStream out;
    private final Random random = new Random();

    private boolean autoAdd;
    private boolean autoRemove;
    private Thread addLoop;
    private Thread removeLoop;

    public Driver(HighLevelDisplay board, Grid grid, Ledger ledger, Flights flights,
                  int[] addPauseMs, int[] removePauseMs, PrintStream out) {
        this.board = board;
        this.ledger = ledger;
        this.flights = flights;
        this.addPause = addPauseMs;
        this.removePause = removePauseMs;
        this.out = out;
    }

    /** The clock shared by the driver and the checks. */
    public static long now() {
        return System.currentTimeMillis();
    }

    /** Adds one flight on a new thread; ignored when the board is full. */
    public void add() {
        int id;
        String flight;
        synchronized (this) {
            if (ledger.full()) return;
            flight = flights.next();
            id = ledger.addStarted(flight, now());
        }
        start(() -> callAdd(id, flight));
    }

    /** Calls deleteRow(0) on a new thread. */
    public void remove() {
        int id = ledger.deleteStarted(now());
        start(() -> callDelete(id));
    }

    public synchronized void setAutoAdd(boolean on) {
        autoAdd = on;
        if (on && addLoop == null) addLoop = start(this::addLoop);
    }

    public synchronized void setAutoRemove(boolean on) {
        autoRemove = on;
        if (on && removeLoop == null) removeLoop = start(this::removeLoop);
    }

    private void addLoop() {
        try {
            while (true) {
                Thread.sleep(pause(addPause));
                int id;
                String flight;
                while (true) {
                    synchronized (this) {
                        if (!autoAdd) {
                            addLoop = null;
                            return;
                        }
                        if (!ledger.full()) {
                            flight = flights.next();
                            id = ledger.addStarted(flight, now());
                            break;
                        }
                    }
                    Thread.sleep(FULL_POLL_MS);
                }
                if (!callAdd(id, flight)) {
                    synchronized (this) {
                        addLoop = null;
                        autoAdd = false;
                    }
                    return;
                }
            }
        } catch (InterruptedException e) {
            // the worker is going away
        }
    }

    private void removeLoop() {
        try {
            while (true) {
                Thread.sleep(pause(removePause));
                int id;
                synchronized (this) {
                    if (!autoRemove) {
                        removeLoop = null;
                        return;
                    }
                    id = ledger.deleteStarted(now());
                }
                if (!callDelete(id)) {
                    synchronized (this) {
                        removeLoop = null;
                        autoRemove = false;
                    }
                    return;
                }
            }
        } catch (InterruptedException e) {
            // the worker is going away
        }
    }

    /** Returns false if the student's code threw. */
    private boolean callAdd(int id, String flight) {
        try {
            board.addRow(flight);
            return true;
        } catch (Throwable e) {
            failed(e);
            return false;
        } finally {
            ledger.addReturned(id, now());
        }
    }

    private boolean callDelete(int id) {
        try {
            board.deleteRow(0);
            return true;
        } catch (Throwable e) {
            failed(e);
            return false;
        } finally {
            ledger.deleteReturned(id, now());
        }
    }

    private void failed(Throwable e) {
        out.println("Board call failed: " + e);
        boolean first = !ledger.suspended();
        ledger.callFailed(String.valueOf(e));
        if (first) out.println("Checks paused until the board restarts.");
    }

    private int pause(int[] range) {
        return range[0] + random.nextInt(range[1] - range[0] + 1);
    }

    private static Thread start(Runnable r) {
        Thread t = new Thread(r);
        t.setDaemon(true);
        t.start();
        return t;
    }
}
