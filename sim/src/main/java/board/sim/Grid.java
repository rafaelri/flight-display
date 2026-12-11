package board.sim;

import board.CharacterDisplay;

/**
 * The 20 x 30 character grid. Each write is atomic and nothing more, so races in the student's code
 * show on the board exactly as they happen.
 */
public final class Grid implements CharacterDisplay {

    public static final int ROWS = 20;
    public static final int COLS = 30;

    // Students get this object as their display and may lock on it, so the grid locks on its own object.
    private final Object lock = new Object();
    private final char[][] cells = new char[ROWS][COLS];
    private String outOfRange;
    private boolean warned;

    public Grid() {
        for (char[] row : cells) java.util.Arrays.fill(row, ' ');
    }

    @Override
    public int rows() {
        return ROWS;
    }

    @Override
    public int cols() {
        return COLS;
    }

    @Override
    public void write(int row, int col, char c) {
        synchronized (lock) {
            if (row < 0 || row >= ROWS || col < 0 || col >= COLS) {
                if (outOfRange == null) outOfRange = "write outside the display at (" + row + "," + col + ")";
                return;
            }
            cells[row][col] = c < 32 ? '?' : c;
        }
    }

    /** A copy of the board, one string of 30 characters per row. */
    public String[] snapshot() {
        synchronized (lock) {
            String[] out = new String[ROWS];
            for (int r = 0; r < ROWS; r++) out[r] = new String(cells[r]);
            return out;
        }
    }

    /** The first out-of-range write, once; afterwards null. */
    public String takeOutOfRangeWarning() {
        synchronized (lock) {
            if (outOfRange == null || warned) return null;
            warned = true;
            return outOfRange;
        }
    }
}
