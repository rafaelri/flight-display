package board;

/** The display "hardware": a grid of characters that can be written one at a time. */
public interface CharacterDisplay {

    int rows();

    int cols();

    void write(int row, int col, char c);
}
