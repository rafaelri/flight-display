package board;

/*
 * Painel de partidas do aeroporto: este é o único arquivo que você edita.
 *
 * O simulador chama addRow e deleteRow(0) a partir de VÁRIAS threads ao mesmo tempo
 * (botões "Add flight" e "Remove first", e os modos "Auto add" e "Auto remove").
 * Esta implementação funciona com uma thread só, mas não é segura com várias:
 * ligue "Auto add" e "Auto remove" e veja o painel se corromper.
 *
 * Sua tarefa:
 *   1. Torne addRow e deleteRow seguros quando chamados por várias threads ao mesmo tempo.
 *      O painel nunca pode mostrar linhas misturadas, repetidas ou fora de ordem.
 *   2. deleteRow deve ESPERAR enquanto o painel estiver vazio, até que um voo seja
 *      adicionado. Hoje ela simplesmente retorna sem fazer nada.
 *
 * O simulador nunca coloca mais de 100 voos no painel; você não precisa tratar o painel cheio.
 *
 * Permitido: tipos básicos, String, StringBuilder, arrays, Math, System.out, Thread.sleep,
 * synchronized, wait(), notify() e notifyAll().
 * Proibido: java.util.concurrent, coleções (java.util), criar threads, reflexão, System.exit.
 *
 * O painel (display) tem 20 linhas por 30 colunas e só sabe escrever um caractere por vez:
 *   display.rows(), display.cols(), display.write(linha, coluna, caractere)
 */
public class FlightBoard implements HighLevelDisplay {

    private final CharacterDisplay display = Hardware.display();

    // Texto de cada voo no painel, de cima para baixo. Só as 20 primeiras linhas aparecem.
    private final String[] text = new String[100];
    private int usedRows = 0;

    // Escreve o texto na linha (se ela estiver visível) e completa com espaços.
    private void updateRow(int row, String str) {
        text[row] = str;
        if (row < display.rows()) {
            for (int i = 0; i < str.length(); i++) {
                display.write(row, i, str.charAt(i));
            }
            for (int i = str.length(); i < display.cols(); i++) {
                display.write(row, i, ' ');
            }
        }
    }

    // Faz a linha piscar durante o tempo dado, para chamar a atenção dos passageiros.
    private void flashRow(int row, int millisecs) throws InterruptedException {
        String txt = text[row];
        for (int i = 0; i * 200 < millisecs; i++) {
            updateRow(row, "");
            Thread.sleep(70);
            updateRow(row, txt);
            Thread.sleep(130);
        }
    }

    // Adiciona um voo depois dos que já estão no painel.
    public void addRow(String str) throws InterruptedException {
        updateRow(usedRows, str);
        flashRow(usedRows, 1000);
        usedRows++;
    }

    // Remove a linha dada; as linhas de baixo sobem uma posição.
    public void deleteRow(int row) throws InterruptedException {
        if (row < usedRows) {
            for (int i = row + 1; i < usedRows; i++) {
                updateRow(i - 1, text[i]);
            }
            usedRows--;
            updateRow(usedRows, "");
            if (usedRows >= display.rows()) {
                flashRow(display.rows() - 1, 1000); // um voo que estava escondido apareceu
            }
        }
    }
}
