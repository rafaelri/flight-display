package board.checker;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class CheckerTest {

    private static String fixture(String name) {
        try {
            return java.nio.file.Files.readString(java.nio.file.Path.of("..", "tests", "e2e", "fixtures", name));
        } catch (java.io.IOException e) {
            throw new RuntimeException(e);
        }
    }

    @Test
    void templateIsAllowed() {
        assertEquals(List.of(), Checker.checkAll(Javac.compile(Javac.template())));
    }

    @Test
    void correctSolutionIsAllowed() {
        assertEquals(List.of(), Checker.checkAll(Javac.compile(fixture("FlightBoardCorrect.java"))));
    }

    @Test
    void noFlashSolutionIsAllowed() {
        assertEquals(List.of(), Checker.checkAll(Javac.compile(fixture("FlightBoardNoFlash.java"))));
    }

    @Test
    void monitorWithStringConcatIsAllowed() {
        String member = "synchronized void log(int n) throws InterruptedException { while (n < 0) wait(); System.out.println(\"rows: \" + n); notifyAll(); }";
        assertEquals(List.of(), Checker.checkAll(Javac.compile(Javac.templateWith(member))));
    }

    @Test
    void hardwareInstallIsRejected() {
        assertTrue(Checker.checkAll(Javac.compile(Javac.templateWith("void q() { Hardware.install(null); }")))
                .contains("Not allowed: board.Hardware.install"));
    }

    @Test
    void simClassesAreRejected() {
        assertTrue(Checker.checkAll(Javac.compile(Javac.templateWith("board.sim.Grid g = null;")))
                .contains("Not allowed: board.sim.Grid"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "void a() { var x = 1; x++; }",
        "int b(int k) { return switch (k) { case 1 -> 10; default -> 0; }; }",
        "String c = \"\"\"\n        text block\n        \"\"\";",
        "void d() throws InterruptedException { Thread.sleep(5); String n = Thread.currentThread().getName(); }",
        "void e() { System.out.println(\"x\"); System.err.println(\"y\"); long t = System.currentTimeMillis(); }",
        "Runnable f = new Runnable() { public void run() { } };",
        "static int g; static void h() { synchronized (FlightBoard.class) { g++; } }",
        "int i = Integer.parseInt(\"3\");",
        "int[] j = {1, 2}; int[] k = j.clone();",
    })
    void allowedIdioms(String member) {
        assertEquals(List.of(), Checker.checkAll(Javac.compile(Javac.templateWith(member))), member);
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "java.util.concurrent.Semaphore s; | Not allowed: java.util.concurrent.Semaphore",
        "void q() { System.exit(0); } | Not allowed: java.lang.System.exit",
        "void q() { Thread.currentThread().stop(); } | Not allowed: java.lang.Thread.stop",
        "void q() { new Thread().start(); } | Not allowed: java.lang.Thread.<init>",
        "Runnable r = () -> {}; | Not allowed: java.lang.invoke.LambdaMetafactory",
        "record P(int a) {} | Not allowed: java.lang.Record",
        "enum E { A } | Not allowed: java.lang.Enum",
        "Object c = getClass(); | Not allowed: java.lang.Class",
        "void q() { java.lang.invoke.MethodType.methodType(void.class); } | Not allowed: java.lang.invoke.MethodType.methodType",
        "Object l = java.lang.invoke.MethodHandles.lookup(); | Not allowed: java.lang.invoke.MethodHandles.lookup",
    })
    void rejectedIdioms(String memberAndMessage) {
        String[] parts = memberAndMessage.split(" \\| ");
        List<String> messages = Checker.checkAll(Javac.compile(Javac.templateWith(parts[0])));
        assertTrue(messages.contains(parts[1]), parts[0] + " -> " + messages);
    }

    @Test
    void secondTopLevelClassIsRejected() {
        String src = Javac.template() + "\nclass Helper {}\n";
        assertTrue(Checker.checkAll(Javac.compile(src)).contains("Only nested classes are allowed: board.Helper"));
    }

    @Test
    void directCallToStringConcatFactoryIsRejected() {
        String member = "void q() throws Throwable { java.lang.invoke.StringConcatFactory.makeConcat(null, null, null); }";
        assertTrue(Checker.checkAll(Javac.compile(Javac.templateWith(member)))
                .contains("Not allowed: java.lang.invoke.StringConcatFactory.makeConcat"));
    }

    private static final String NO_OPS = String.join("\n",
        "    public void addRow(String text) {}", "    public void deleteRow(int row) {}");

    private static List<String> problemsFor(String header, String body) {
        return Checker.checkAll(Javac.compile("package board;\n" + header + " {\n" + NO_OPS + "\n" + body + "\n}"));
    }

    @Test
    void mustImplementHighLevelDisplay() {
        assertEquals(List.of("FlightBoard must implement HighLevelDisplay"),
            problemsFor("public class FlightBoard", ""));
    }

    @Test
    void constructorWithArgumentsOnlyIsRejected() {
        assertEquals(List.of("FlightBoard needs a public constructor with no arguments"),
            problemsFor("public class FlightBoard implements HighLevelDisplay",
                "    public FlightBoard(int x) {}"));
    }

    @Test
    void privateConstructorIsRejected() {
        assertEquals(List.of("FlightBoard needs a public constructor with no arguments"),
            problemsFor("public class FlightBoard implements HighLevelDisplay",
                "    private FlightBoard() {}"));
    }

    @Test
    void abstractClassIsRejected() {
        assertEquals(List.of("FlightBoard must not be abstract"),
            problemsFor("public abstract class FlightBoard implements HighLevelDisplay", ""));
    }

    @Test
    void nestedClassWithoutNoArgConstructorIsFine() {
        assertEquals(List.of(),
            problemsFor("public class FlightBoard implements HighLevelDisplay",
                "    static class Pair { Pair(int a) {} }"));
    }
}
