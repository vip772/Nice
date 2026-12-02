import android.os.Bundle;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import com.nice.mm.runtime.config.GroupLeaveFavoritesProtocol;

public final class GroupLeaveMonitorFavoriteUiCodecChecks {
    private static int assertions;
    private static Method decode;
    private static void check(boolean ok, String message) {
        assertions++;
        if (!ok) throw new AssertionError(message);
    }
    private static Bundle row(String id) {
        Bundle row = new Bundle();
        row.putString("id", id);
        row.putString("title", "favorite " + id);
        row.putString("snippet", "summary");
        row.putInt("type", 2);
        row.putStringArrayList("tags", new ArrayList<>(List.of("tag")));
        row.putLong("totalSize", 1L);
        row.putLong("updateTime", 1L);
        return row;
    }
    private static Bundle page(int count) {
        Bundle page = new Bundle();
        page.putInt("version", GroupLeaveFavoritesProtocol.VERSION);
        page.putString("account", "account");
        page.putString("cursor", "");
        page.putBoolean("hasMore", false);
        ArrayList<Bundle> rows = new ArrayList<>();
        for (int i = 1; i <= count; i++) rows.add(row(Integer.toString(i)));
        page.putParcelableArrayList("rows", rows);
        return page;
    }
    private static Object accept(Bundle page, String cursor) throws Exception {
        Object value = decode.invoke(null, page, cursor);
        assertions++;
        return value;
    }
    private static void reject(Bundle page, String cursor, String what) throws Exception {
        try { decode.invoke(null, page, cursor); throw new AssertionError("accepted " + what); }
        catch (InvocationTargetException expected) {
            if (!(expected.getCause() instanceof IllegalStateException)) throw expected;
            assertions++;
        }
    }
    @SuppressWarnings("unchecked")
    private static ArrayList<Bundle> rows(Bundle page) { return page.getParcelableArrayList("rows"); }
    public static void main(String[] args) throws Exception {
        decode = Class.forName("com.nice.mm.ui.GroupLeaveMonitorPickersKt")
                .getDeclaredMethod("decodeMonitorFavoritePage", Bundle.class, String.class);
        decode.setAccessible(true);
        accept(page(20), "");
        reject(page(21), "", "21 rows");
        Bundle value = page(0);
        value.putBoolean("hasMore", true); value.putString("cursor", "next");
        accept(value, ""); reject(value, "next", "cursor without progress");
        value.putString("cursor", "x".repeat(128)); accept(value, "");
        value.putString("cursor", "x".repeat(129)); reject(value, "", "oversized cursor");

        value = page(1); rows(value).get(0).putString("title", "x".repeat(256)); accept(value, "");
        rows(value).get(0).putString("title", "x".repeat(257)); reject(value, "", "oversized title");
        value = page(1); rows(value).get(0).putString("snippet", "x".repeat(512)); accept(value, "");
        rows(value).get(0).putString("snippet", "x".repeat(513)); reject(value, "", "oversized snippet");
        value = page(1); value.putString("account", "x".repeat(512)); accept(value, "");
        value.putString("account", "x".repeat(513)); reject(value, "", "oversized account");
        value.putString("account", ""); reject(value, "", "empty account");

        value = page(1); rows(value).get(0).putStringArrayList("tags",
                new ArrayList<>(java.util.Collections.nCopies(GroupLeaveFavoritesProtocol.MAX_TAGS, "t".repeat(GroupLeaveFavoritesProtocol.MAX_TAG_CHARS))));
        rows(value).get(0).putLong("totalSize", Long.MAX_VALUE);
        rows(value).get(0).putLong("updateTime", Long.MAX_VALUE);
        accept(value, "");
        rows(value).get(0).putStringArrayList("tags", new ArrayList<>(java.util.Collections.nCopies(9, "tag")));
        reject(value, "", "too many tags");
        rows(value).get(0).putStringArrayList("tags", new ArrayList<>(List.of("x".repeat(25))));
        reject(value, "", "oversized tag");
        rows(value).get(0).putStringArrayList("tags", new ArrayList<>(List.of("tag")));
        rows(value).get(0).putLong("totalSize", -1L); reject(value, "", "negative totalSize");
        rows(value).get(0).putLong("totalSize", 0L); rows(value).get(0).putLong("updateTime", -1L);
        reject(value, "", "negative updateTime");

        value = page(2); rows(value).get(1).putString("id", "1"); reject(value, "", "duplicate page identity");
        for (String id : new String[]{"0", "-1", "9223372036854775808", "invalid"}) {
            value = page(1); rows(value).get(0).putString("id", id); reject(value, "", "invalid favorite " + id);
        }
        value = page(1); value.putInt("version", 2); reject(value, "", "wrong protocol version");
        value = page(1); rows(value).get(0).putString("title", "bad\u0000title"); reject(value, "", "NUL title");
        value = page(1); rows(value).get(0).putString("title", "bad\ud800"); reject(value, "", "invalid surrogate title");
        value = page(1); rows(value).get(0).putInt("type", -1); accept(value, "");
        rows(value).get(0).putInt("type", 256); reject(value, "", "invalid type");
        System.out.println("PASS " + assertions + " current Kotlin favorite UI decoder checks with tags/size/time bounds, page/cursor/identity/text/type limits");
    }
}
