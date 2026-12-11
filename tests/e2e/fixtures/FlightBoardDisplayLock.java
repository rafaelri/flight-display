package board;

// Correta, mas usando o próprio display como monitor. Usada só nos testes.
public class FlightBoard implements HighLevelDisplay {

    private final CharacterDisplay display = Hardware.display();
    private final String[] text = new String[100];
    private int usedRows = 0;

    private void updateRow(int row, String str) {
        text[row] = str;
        if (row < display.rows()) {
            for (int i = 0; i < str.length(); i++) display.write(row, i, str.charAt(i));
            for (int i = str.length(); i < display.cols(); i++) display.write(row, i, ' ');
        }
    }

    private void flashRow(int row, int millisecs) throws InterruptedException {
        String txt = text[row];
        for (int i = 0; i * 200 < millisecs; i++) {
            updateRow(row, "");
            Thread.sleep(70);
            updateRow(row, txt);
            Thread.sleep(130);
        }
    }

    public void addRow(String str) throws InterruptedException {
        synchronized (display) {
        updateRow(usedRows, str);
        flashRow(usedRows, 1000);
        usedRows++;
        display.notifyAll();
        }
    }

    public void deleteRow(int row) throws InterruptedException {
        synchronized (display) {
        while (usedRows == 0) display.wait();
        if (row < usedRows) {
            for (int i = row + 1; i < usedRows; i++) updateRow(i - 1, text[i]);
            usedRows--;
            updateRow(usedRows, "");
            if (usedRows >= display.rows()) flashRow(display.rows() - 1, 1000);
        }
        }
    }
}
