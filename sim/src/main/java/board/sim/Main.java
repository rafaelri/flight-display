package board.sim;

import board.FlightBoard;
import board.Hardware;

/** Entry point inside the simulation worker. */
public final class Main {

    private static final int FRAME_MS = 40;
    private static final int COMMAND_MS = 50;

    private Main() {}

    public static void main(String[] args) {
        Grid grid = new Grid();
        Ledger ledger = new Ledger();
        Hardware.install(grid);

        // Frames start first, so a constructor that blocks or throws still leaves a live, empty board.
        Thread frames = new Thread(() -> {
            try {
                while (true) {
                    String warning = grid.takeOutOfRangeWarning();
                    if (warning != null) System.out.println(warning);
                    Web.postFrame(Frame.encode(ledger, grid, ledger.check(grid.snapshot(), Driver.now()), ledger.full()));
                    Thread.sleep(FRAME_MS);
                }
            } catch (InterruptedException e) {
                // the worker is going away
            } catch (Throwable e) {
                Web.reportCrash("the board stopped drawing: " + e);
            }
        });
        frames.start();

        FlightBoard board;
        try {
            board = new FlightBoard();
        } catch (Throwable e) {
            Web.reportCrash(String.valueOf(e)); // the page prints "Program stopped: …" and shows the crash
            return;
        }
        Driver driver = new Driver(board, grid, ledger, new Flights(System.currentTimeMillis()),
                Driver.ADD_PAUSE_MS, Driver.REMOVE_PAUSE_MS, System.out);

        Thread commands = new Thread(() -> {
            try {
                while (true) {
                    String cmd = Web.pollCommand();
                    if (cmd == null) {
                        Thread.sleep(COMMAND_MS);
                    } else if (cmd.equals("add")) {
                        driver.add();
                    } else if (cmd.equals("remove")) {
                        driver.remove();
                    } else if (cmd.startsWith("autoAdd:")) {
                        driver.setAutoAdd(cmd.endsWith("1"));
                    } else if (cmd.startsWith("autoRemove:")) {
                        driver.setAutoRemove(cmd.endsWith("1"));
                    }
                }
            } catch (InterruptedException e) {
                // the worker is going away
            }
        });
        commands.start();
    }
}
