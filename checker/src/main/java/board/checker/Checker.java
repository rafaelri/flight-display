package board.checker;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Rejects compiled student classes that use anything outside the allowlist.
 * Written without regex/streams/reflection so TeaVM can compile it to JavaScript.
 */
public final class Checker {

    private static final String OWN = "board/FlightBoard";

    private static final Set<String> ALLOWED_CLASSES = new HashSet<>(Arrays.asList(
        "java/lang/Object", "java/lang/String", "java/lang/StringBuilder", "java/lang/CharSequence",
        "java/lang/Comparable", "java/lang/Number", "java/lang/Integer", "java/lang/Long", "java/lang/Short",
        "java/lang/Byte", "java/lang/Character", "java/lang/Boolean", "java/lang/Float", "java/lang/Double",
        "java/lang/Math", "java/lang/System", "java/lang/Thread", "java/lang/Runnable", "java/lang/Throwable",
        "java/lang/Exception", "java/lang/RuntimeException", "java/lang/Error", "java/lang/InterruptedException",
        "java/lang/IllegalStateException", "java/lang/IllegalArgumentException",
        "java/lang/IllegalMonitorStateException", "java/lang/ArithmeticException",
        "java/lang/IndexOutOfBoundsException", "java/lang/ArrayIndexOutOfBoundsException",
        "java/lang/NullPointerException", "java/lang/NumberFormatException",
        "java/lang/CloneNotSupportedException", "java/lang/Override",
        "java/io/PrintStream", "java/io/Serializable",
        "board/HighLevelDisplay", "board/CharacterDisplay", "board/Hardware"));

    /** May appear (string concatenation bootstrap) but their members may not be used. */
    private static final Set<String> BOOTSTRAP_ONLY = new HashSet<>(Arrays.asList(
        "java/lang/invoke/StringConcatFactory", "java/lang/invoke/MethodHandles$Lookup",
        "java/lang/invoke/MethodHandles", // outer class of Lookup, named in the InnerClasses table
        "java/lang/invoke/MethodType", "java/lang/invoke/CallSite"));

    private static final Set<String> THREAD_MEMBERS = new HashSet<>(Arrays.asList(
        "currentThread", "sleep", "getName", "wait", "notify", "notifyAll", "equals", "hashCode", "toString"));

    private static final Set<String> SYSTEM_MEMBERS = new HashSet<>(Arrays.asList(
        "out", "err", "currentTimeMillis", "nanoTime", "identityHashCode", "arraycopy", "lineSeparator"));

    private Checker() {}

    /** All problems in all classes, sorted and de-duplicated; empty means allowed. */
    public static List<String> checkAll(Map<String, byte[]> classes) {
        Set<String> all = new TreeSet<>();
        for (Map.Entry<String, byte[]> e : classes.entrySet()) all.addAll(check(e.getKey(), e.getValue()));
        return new ArrayList<>(all);
    }

    /** Problems in one class file ("board/X.class"), sorted and de-duplicated; empty means allowed. */
    public static List<String> check(String classFileName, byte[] bytes) {
        return new Parsed(bytes).problems();
    }

    private static boolean isOwn(String internalName) {
        return internalName.equals(OWN) || internalName.startsWith(OWN + "$");
    }

    private static String dotted(String internalName) {
        return internalName.replace('/', '.');
    }

    /** One parsed class file. */
    private static final class Parsed {
        private final byte[] b;
        private int pos;
        private int[] tag;
        private String[] utf8;
        private int[] refA;
        private int[] refB;
        private boolean[] referencedByHandle;
        private final List<Integer> descriptors = new ArrayList<>();
        private int thisClass;
        private int accessFlags;
        private final List<String> interfaceNames = new ArrayList<>();
        private boolean hasPublicNoArgConstructor;

        Parsed(byte[] bytes) {
            this.b = bytes;
            parse();
        }

        private int u1() { return b[pos++] & 0xff; }
        private int u2() { return (u1() << 8) | u1(); }
        private int u4() { return (u2() << 16) | u2(); }

        private void parse() {
            pos = 8; // magic + versions
            int count = u2();
            tag = new int[count];
            utf8 = new String[count];
            refA = new int[count];
            refB = new int[count];
            referencedByHandle = new boolean[count];
            for (int i = 1; i < count; i++) {
                int t = u1();
                tag[i] = t;
                switch (t) {
                    case 1: utf8[i] = readUtf8(u2()); break;
                    case 7: case 8: case 16: case 19: case 20: refA[i] = u2(); break; // Class, String, MethodType, Module, Package
                    case 3: case 4: pos += 4; break;
                    case 5: case 6: pos += 8; i++; break;                            // two slots
                    case 9: case 10: case 11: case 12: case 17: case 18: refA[i] = u2(); refB[i] = u2(); break;
                    case 15: refA[i] = u1(); refB[i] = u2(); break;                   // MethodHandle
                    default: throw new IllegalArgumentException("unknown constant pool tag " + t);
                }
            }
            for (int i = 1; i < count; i++) {
                if (tag[i] == 15) referencedByHandle[refB[i]] = true;
                if (tag[i] == 12) descriptors.add(refB[i]);
                if (tag[i] == 16) descriptors.add(refA[i]);
            }
            accessFlags = u2();
            thisClass = u2();
            pos += 2; // super
            int interfaces = u2();
            for (int k = 0; k < interfaces; k++) interfaceNames.add(className(u2()));
            for (int pass = 0; pass < 2; pass++) { // fields, methods
                int members = u2();
                for (int m = 0; m < members; m++) {
                    int access = u2();
                    String name = utf8[u2()];
                    int descriptor = u2();
                    descriptors.add(descriptor);
                    if (pass == 1 && (access & 0x0001) != 0 && "<init>".equals(name)
                            && "()V".equals(utf8[descriptor])) {
                        hasPublicNoArgConstructor = true;
                    }
                    readAttributes();
                }
            }
            readAttributes();
        }

        private void readAttributes() {
            int attrs = u2();
            for (int a = 0; a < attrs; a++) {
                String name = utf8[u2()];
                int length = u4();
                if ("Signature".equals(name)) {
                    descriptors.add(u2());
                } else {
                    pos += length;
                }
            }
        }

        /** Modified UTF-8 as used in class files. */
        private String readUtf8(int length) {
            StringBuilder sb = new StringBuilder(length);
            int end = pos + length;
            while (pos < end) {
                int c = b[pos++] & 0xff;
                if (c < 0x80) {
                    sb.append((char) c);
                } else if ((c & 0xe0) == 0xc0) {
                    sb.append((char) (((c & 0x1f) << 6) | (b[pos++] & 0x3f)));
                } else {
                    int c2 = b[pos++] & 0x3f;
                    int c3 = b[pos++] & 0x3f;
                    sb.append((char) (((c & 0x0f) << 12) | (c2 << 6) | c3));
                }
            }
            return sb.toString();
        }

        private String className(int classIndex) {
            return utf8[refA[classIndex]];
        }

        /** The student class is instantiated with "new FlightBoard()" and used as a HighLevelDisplay. */
        private void addStructureProblems(Set<String> problems) {
            if ((accessFlags & 0x0600) != 0) { // ABSTRACT or INTERFACE
                problems.add("FlightBoard must not be abstract");
                return;
            }
            if (!interfaceNames.contains("board/HighLevelDisplay")) {
                problems.add("FlightBoard must implement HighLevelDisplay");
            }
            if (!hasPublicNoArgConstructor) {
                problems.add("FlightBoard needs a public constructor with no arguments");
            }
        }

        List<String> problems() {
            Set<String> problems = new TreeSet<>();
            String self = className(thisClass);
            if (!isOwn(self)) {
                problems.add("Only nested classes are allowed: " + dotted(self));
                return new ArrayList<>(problems);
            }
            if (self.equals(OWN)) addStructureProblems(problems);
            Set<String> classes = new HashSet<>();
            for (int i = 1; i < tag.length; i++) {
                if (tag[i] == 7) addClassName(utf8[refA[i]], classes);
            }
            for (int idx : descriptors) addDescriptorTypes(utf8[idx], classes);
            for (String c : classes) {
                if (!isOwn(c) && !ALLOWED_CLASSES.contains(c) && !BOOTSTRAP_ONLY.contains(c)) {
                    problems.add("Not allowed: " + dotted(c));
                }
            }
            for (int i = 1; i < tag.length; i++) {
                if (tag[i] != 9 && tag[i] != 10 && tag[i] != 11) continue;
                String owner = className(refA[i]);
                String member = utf8[refA[refB[i]]];
                if (!memberAllowed(owner, member, referencedByHandle[i])) {
                    problems.add("Not allowed: " + dotted(owner) + "." + member);
                }
            }
            return new ArrayList<>(problems);
        }
    }

    private static boolean memberAllowed(String owner, String member, boolean fromBootstrapHandle) {
        switch (owner) {
            case "java/lang/Thread":
                return THREAD_MEMBERS.contains(member);
            case "java/lang/System":
                return SYSTEM_MEMBERS.contains(member);
            case "board/Hardware":
                return member.equals("display");
            default:
                if (BOOTSTRAP_ONLY.contains(owner)) {
                    return fromBootstrapHandle && owner.equals("java/lang/invoke/StringConcatFactory")
                            && member.equals("makeConcatWithConstants");
                }
                return true; // the class itself is checked separately
        }
    }

    private static void addClassName(String name, Set<String> out) {
        if (name.startsWith("[")) {
            addDescriptorTypes(name, out);
        } else {
            out.add(name);
        }
    }

    /** Adds every object type "Lname;" (or "Lname<") found in a descriptor or signature. */
    private static void addDescriptorTypes(String descriptor, Set<String> out) {
        if (descriptor == null) return;
        int i = 0;
        int n = descriptor.length();
        while (i < n) {
            char c = descriptor.charAt(i);
            boolean typeStart = c == 'L' && (i == 0 || "([;)<>*+-^:".indexOf(descriptor.charAt(i - 1)) >= 0
                    || isPrimitiveCode(descriptor.charAt(i - 1)));
            if (typeStart) {
                int j = i + 1;
                while (j < n && descriptor.charAt(j) != ';' && descriptor.charAt(j) != '<') j++;
                out.add(descriptor.substring(i + 1, j));
                i = j + 1;
                if (j < n && descriptor.charAt(j) == '<') i = j + 1;
            } else {
                i++;
            }
        }
    }

    private static boolean isPrimitiveCode(char c) {
        return "BCDFIJSZV".indexOf(c) >= 0;
    }
}
