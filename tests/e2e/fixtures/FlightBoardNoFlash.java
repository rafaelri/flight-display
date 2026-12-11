package board;

// Correta e sem piscar, para encher o painel rápido nos testes.
public class FlightBoard implements HighLevelDisplay {

    private final CharacterDisplay display = Hardware.display();
    private final String[] text = new String[100];
    private int usedRows = 0;

    public synchronized void addRow(String str) {
        text[usedRows] = str;
        if (usedRows < display.rows()) {
            for (int i = 0; i < str.length(); i++) {
                display.write(usedRows, i, str.charAt(i));
            }
        }
        usedRows++;
        notifyAll();
    }

    public synchronized void deleteRow(int row) throws InterruptedException {
        while (usedRows == 0) {
            wait();
        }
        for (int i = row + 1; i < usedRows; i++) {
            text[i - 1] = text[i];
        }
        usedRows--;
        for (int r = 0; r < display.rows(); r++) {
            String s = r < usedRows ? text[r] : "";
            for (int c = 0; c < display.cols(); c++) {
                display.write(r, c, c < s.length() ? s.charAt(c) : ' ');
            }
        }
    }
}
