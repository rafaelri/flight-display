package board;

/** A departures board that shows whole rows of text. Implemented by the student's FlightBoard. */
public interface HighLevelDisplay {

    /** Adds a row after the rows already on the board. */
    void addRow(String text) throws InterruptedException;

    /** Removes the given row; the rows below move up. */
    void deleteRow(int row) throws InterruptedException;
}
