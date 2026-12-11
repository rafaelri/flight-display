package board.sim;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class TemplateTest {

    @Test
    void webTemplateIsTheSameFile() throws Exception {
        assertEquals(Files.readString(Path.of("src/main/java/board/FlightBoard.java")),
                Files.readString(Path.of("../web/FlightBoard.java")));
    }
}
