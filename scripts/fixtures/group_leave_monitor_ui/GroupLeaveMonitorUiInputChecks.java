import java.lang.reflect.Method;
import java.util.Collections;

public final class GroupLeaveMonitorUiInputChecks {
    private static int assertions;
    private static void check(boolean condition, String message) {
        assertions++;
        if (!condition) throw new AssertionError(message);
    }
    private static boolean accepts(Method method, String field, String text, int max) throws Exception {
        return (Boolean) method.invoke(null, field, text, max);
    }
    public static void main(String[] args) throws Exception {
        Class<?> screen = Class.forName("com.nice.mm.ui.GroupLeaveMonitorScreensKt");
        Method input = screen.getDeclaredMethod("acceptsMonitorText", String.class, String.class, int.class);
        input.setAccessible(true);
        String sequence = String.join(",", Collections.nCopies(64, "favorite"));
        for (String field : new String[]{"media_sequence", "mediaSequence"}) {
            check(accepts(input, field, sequence, 1024), field + " rejects 64 favorite tokens");
            check(!accepts(input, field, sequence + ",image", 1024), field + " accepts 65th task");
            check(accepts(input, field, "x".repeat(1024), 1024), field + " rejects 1024 characters");
            check(!accepts(input, field, "x".repeat(1025), 1024), field + " accepts 1025 characters");
            check(!accepts(input, field, "image\u0000", 1024), field + " accepts NUL");
        }
        String favorites = String.join("|", Collections.nCopies(64, " 7 "));
        for (String field : new String[]{"join_favorites", "left_favorites", "joinFavorites", "leftFavorites"}) {
            check(accepts(input, field, favorites, 65536), field + " rejects 64 favorite IDs");
            check(!accepts(input, field, favorites + ",7", 65536), field + " accepts 65th favorite");
            check(!accepts(input, field, "1".repeat(65537), 65536), field + " accepts oversized whole paste");
        }
        check(accepts(input, "joinText", "x".repeat(32768), 32768), "text max boundary");
        check(!accepts(input, "joinText", "x".repeat(32769), 32768), "oversized text paste");
        System.out.println("PASS " + assertions + " compiled UI input checks: real 64-task sequence accepted; 65th task/favorite and oversized whole paste rejected; global+nested paths");
    }
}
