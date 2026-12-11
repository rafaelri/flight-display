package board.sim;

import java.util.Set;

/**
 * One frame for the page. First line: adding|removing|waiting|full|corrupt rows (comma-separated)|flags
 * (tab-separated); then the 20 board rows, separated by newlines.
 */
public final class Frame {

    private Frame() {}

    public static String encode(Ledger l, Grid g, Set<Integer> corrupt, boolean full) {
        StringBuilder b = new StringBuilder();
        b.append(l.adding()).append('|').append(l.removing()).append('|').append(l.waiting()).append('|')
                .append(full ? 1 : 0).append('|');
        boolean first = true;
        for (int r : new java.util.TreeSet<>(corrupt)) {
            if (!first) b.append(',');
            b.append(r);
            first = false;
        }
        b.append('|').append(String.join("\t", l.flags()));
        for (String row : g.snapshot()) b.append('\n').append(row);
        return b.toString();
    }
}
