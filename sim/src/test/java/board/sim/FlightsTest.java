package board.sim;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class FlightsTest {

    @Test
    void flightsAreUniqueAndFit() {
        Flights f = new Flights(1);
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < 500; i++) {
            String s = f.next();
            assertTrue(s.length() <= 30, s);
            assertTrue(s.equals(s.strip()), "no leading/trailing spaces: '" + s + "'");
            assertTrue(seen.add(s), s);
        }
    }
}
