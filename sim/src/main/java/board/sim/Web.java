package board.sim;

import org.teavm.jso.JSBody;

/** The only place that talks to the browser (the simulation worker's global scope). */
final class Web {
    private Web() {}

    @JSBody(params = "frame", script = "self.postMessage({type: 'frame', data: frame});")
    static native void postFrame(String frame);

    /** Next queued command (add, remove, autoAdd:1|0, autoRemove:1|0), or null. */
    @JSBody(script = "return (self.__commands && self.__commands.length) ? self.__commands.shift() : null;")
    static native String pollCommand();

    /** Tells the page the program stopped, so the status says "Simulation crashed" instead of "Built". */
    @JSBody(params = "message", script = "self.postMessage({type: 'crashed', message: message});")
    static native void reportCrash(String message);
}
