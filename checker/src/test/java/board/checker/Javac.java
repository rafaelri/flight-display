package board.checker;

import java.io.IOException;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;
import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;

/** Test helper: compiles student-shaped source with the JDK's javac, like the browser does. */
final class Javac {
    private Javac() {}

    static final Path TEMPLATE = Path.of("..", "web", "FlightBoard.java");

    static String template() {
        try {
            return Files.readString(TEMPLATE, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    /** The template with {@code member} inserted as the first member of the class. */
    static String templateWith(String member) {
        String header = "implements HighLevelDisplay {";
        return template().replace(header, header + "\n    " + member + "\n");
    }

    /** Class files keyed like the browser compiler's output: "board/FlightBoard.class". */
    static Map<String, byte[]> compile(String source) {
        try {
            Path dir = Files.createTempDirectory("javac");
            Path src = dir.resolve("FlightBoard.java");
            Path out = dir.resolve("out");
            Files.createDirectories(out);
            Files.writeString(src, source, StandardCharsets.UTF_8);
            JavaCompiler javac = ToolProvider.getSystemJavaCompiler();
            StringWriter errors = new StringWriter();
            boolean ok = javac.getTask(errors, null, null,
                    List.of("--release", "17", "-classpath", System.getProperty("java.class.path"), "-d", out.toString()),
                    null, javac.getStandardFileManager(null, null, StandardCharsets.UTF_8).getJavaFileObjects(src.toFile()))
                    .call();
            if (!ok) throw new AssertionError("javac failed:\n" + errors);
            Map<String, byte[]> classes = new TreeMap<>();
            try (Stream<Path> files = Files.walk(out)) {
                for (Path p : (Iterable<Path>) files.filter(f -> f.toString().endsWith(".class"))::iterator) {
                    classes.put(out.relativize(p).toString().replace('\\', '/'), Files.readAllBytes(p));
                }
            }
            return classes;
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }
}
