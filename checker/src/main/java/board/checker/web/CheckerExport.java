package board.checker.web;

import board.checker.Checker;
import org.teavm.jso.JSExport;
import org.teavm.jso.typedarrays.Int8Array;

/** JavaScript entry point (built by TeaVM into checker.js, an ES module). */
public final class CheckerExport {

    private CheckerExport() {}

    /** Problems found in one class file, one per line; "" means allowed. */
    @JSExport
    public static String check(String classFileName, Int8Array bytes) {
        byte[] b = new byte[bytes.getLength()];
        for (int i = 0; i < b.length; i++) b[i] = bytes.get(i);
        return String.join("\n", Checker.check(classFileName, b));
    }

    public static void main(String[] args) {
    }
}
