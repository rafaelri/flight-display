package board.sim;

import java.util.Random;

/** Generates departures such as "SK 1402  GOTHENBURG      12:05": unique, at most 30 characters. */
public final class Flights {

    private static final String[] AIRLINES = {"SK", "LH", "AF", "KL", "BA", "LA", "G3", "AD", "TP", "IB", "AA", "UA"};
    private static final String[] CITIES = {
        "GOTHENBURG", "FRANKFURT", "PARIS", "AMSTERDAM", "LONDON", "SAO PAULO", "RIO DE JANEIRO", "RECIFE",
        "LISBOA", "MADRID", "NEW YORK", "CHICAGO", "BUENOS AIRES", "SANTIAGO", "BRASILIA", "SALVADOR",
        "FORTALEZA", "MANAUS", "PORTO ALEGRE", "CURITIBA"};

    private final Random random;
    private int number = 1000;

    public Flights(long seed) {
        random = new Random(seed);
    }

    public synchronized String next() {
        String airline = AIRLINES[random.nextInt(AIRLINES.length)];
        String city = CITIES[random.nextInt(CITIES.length)];
        int hour = random.nextInt(24);
        int minute = random.nextInt(12) * 5;
        return airline + " " + pad(String.valueOf(number++), 4) + "  " + pad(city, 14) + " " + two(hour) + ":" + two(minute);
    }

    private static String pad(String s, int width) {
        StringBuilder b = new StringBuilder(s);
        while (b.length() < width) b.append(' ');
        return b.toString();
    }

    private static String two(int n) {
        return n < 10 ? "0" + n : String.valueOf(n);
    }
}
