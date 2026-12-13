package jrace.detector;

/** Race kinds as bit flags, named "earlier access - current access". */
public final class RaceKind {
    public static final int NONE = 0;
    /** An earlier write races with the current read. */
    public static final int WRITE_READ = 1;
    /** An earlier write races with the current write. */
    public static final int WRITE_WRITE = 2;
    /** An earlier read races with the current write. */
    public static final int READ_WRITE = 4;

    private RaceKind() {
    }

    public static String label(int kind) {
        switch (kind) {
            case WRITE_READ:
                return "write-read";
            case WRITE_WRITE:
                return "write-write";
            case READ_WRITE:
                return "read-write";
            default:
                StringBuilder sb = new StringBuilder();
                for (int k : new int[] {WRITE_READ, WRITE_WRITE, READ_WRITE}) {
                    if ((kind & k) != 0) {
                        sb.append(sb.length() == 0 ? "" : "+").append(label(k));
                    }
                }
                return sb.length() == 0 ? "none" : sb.toString();
        }
    }

    public static boolean previousIsWrite(int kind) {
        return kind != READ_WRITE;
    }

    public static boolean currentIsWrite(int kind) {
        return kind != WRITE_READ;
    }
}
