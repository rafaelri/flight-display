package board;

/** Gives the student's class the display of the running board. */
public final class Hardware {

    private static volatile CharacterDisplay display;

    private Hardware() {}

    public static CharacterDisplay display() {
        return display;
    }

    /** Used by the simulation before the student's class is created. Not available to students. */
    public static void install(CharacterDisplay d) {
        display = d;
    }
}
