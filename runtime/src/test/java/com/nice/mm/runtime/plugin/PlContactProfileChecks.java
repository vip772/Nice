package com.nice.mm.runtime.plugin;

import android.app.Application;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.runtime.host.HostDirectory.ScriptProfileField;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static com.nice.mm.runtime.plugin.PluginCapabilitiesChecks.*;

/** PL field contract through actual BeanShell; native DB/Cursors are explicit doubles. */
public final class PlContactProfileChecks {
    private static final String OTHER_SQL = "SELECT CASE WHEN typeof(lvbuff)='blob' THEN substr(lvbuff,1,262145) END FROM rcontact WHERE username=? LIMIT 1";
    private static final String SELF_SQL = "SELECT substr(value,1,4097) FROM userinfo WHERE id=? LIMIT 1";
    private static final String SELF_REGION_SQL = "SELECT (" + SELF_SQL + "),(" + SELF_SQL + ")";

    static byte[] lv(int gender, String province, String city) throws Exception {
        var bytes = new ByteArrayOutputStream();
        var out = new DataOutputStream(bytes);
        out.writeByte('{'); out.writeInt(0); out.writeInt(gender);
        if (province != null) {
            out.writeShort(0); out.writeLong(0); out.writeInt(0);
            out.writeShort(0); out.writeShort(0); out.writeInt(0); out.writeInt(0);
            out.writeShort(0); out.writeShort(0); out.writeInt(0); out.writeInt(0);
            out.writeShort(0); text(out, province); text(out, city);
        }
        out.writeByte('}');
        return bytes.toByteArray();
    }
    private static void text(DataOutputStream out, String value) throws Exception {
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        out.writeShort(bytes.length); out.write(bytes);
    }
    private static void expect(String message, Work work) throws Throwable {
        try { work.run(); }
        catch (IllegalArgumentException | IllegalStateException expected) {
            if (!message.equals(expected.getMessage())) throw new AssertionError(expected);
            return;
        }
        throw new AssertionError("Expected refusal: " + message);
    }

    static void verify(FeatureContext feature, Path root, List<Throwable> errors) throws Throwable {
        byte[] normal = lv(2,"East","East"), spaces = lv(0," West ","海"), truncated = lv(1,null,null);
        byte[] invalid = normal.clone(); invalid[invalid.length - 1] = 'x';
        byte[] exactInput = Arrays.copyOf(normal, 262144); exactInput[262143] = '}';
        byte[] bigInput = Arrays.copyOf(exactInput, 262145);
        byte[] exactText = lv(1,"x".repeat(4096),"y"), bigText = lv(1,"x".repeat(4097),"y");
        PluginOwner owner = new PluginOwner(feature, new Application(), "pl-profile", root, (id, state) -> {});
        gp0.j1.Database previous = gp0.j1.STORE.f;
        gp0.j1.Database db = new gp0.j1.Database();
        gp0.j1.STORE.f = db;
        AtomicInteger queries = new AtomicInteger();
        String[] self = {"1", " Lake ", "Lake"};
        db.scriptProfile = (sql, args) -> {
            queries.incrementAndGet();
            if (sql.equals(SELF_SQL)) {
                check(args.length == 1);
                Object val = switch (args[0]) {
                    case "12290" -> self[0];
                    case "12293" -> self[1];
                    case "12292" -> self[2];
                    default -> throw new AssertionError("Unexpected self field");
                };
                return List.<Object[]>of(new Object[]{val});
            }
            if (sql.equals(SELF_REGION_SQL)) {
                check(Arrays.equals(args, new String[]{"12293", "12292"}));
                return List.<Object[]>of(new Object[]{self[1], self[2]});
            }
            check(sql.equals(OTHER_SQL) && args.length == 1);
            if (args[0].equals("missing")) return List.of();
            byte[] blob = switch (args[0]) {
                case "normal" -> normal;
                case "spaces" -> spaces;
                case "short" -> truncated;
                case "invalid" -> invalid;
                case "null-blob" -> null;
                case "max-input" -> exactInput;
                case "big-input" -> bigInput;
                case "max-text" -> exactText;
                case "big-text" -> bigText;
                case "changes-account" -> { db.accountValue = "different"; yield normal; }
                case "changes-db" -> { gp0.j1.STORE.f = new gp0.j1.Database(); yield normal; }
                default -> throw new AssertionError("Unexpected other contact projection");
            };
            return List.<Object[]>of(new Object[]{blob});
        };
        try {
            owner.start("""
                    nice.usePlCompatibility();
                    void empty(value) {
                        if (getFriendGender(null) != 0 || !getFriendCity(" ").isEmpty()
                            || !getFriendProvince("\u3000\u00a0").isEmpty() || !getFriendRegion(null).isEmpty()
                            || getGroupMemberGender(null, "normal") != 0 || !getGroupMemberProvince("\u3000", "normal").isEmpty()
                            || !getGroupMemberCity("group@chatroom", null).isEmpty() || !getGroupMemberRegion("", "normal").isEmpty())
                            throw new AssertionError("blank ABI");
                    }
                    void fields(value) {
                        if (getFriendGender("account") != 1 || !getFriendProvince("account").equals(" Lake ")
                            || !getFriendCity("account").equals("Lake") || !getFriendRegion("account").equals("Lake"))
                            throw new AssertionError("self-value and self-region contract");
                        if (getFriendGender("normal") != 2 || !getFriendProvince("normal").equals("East")
                            || !getFriendCity("normal").equals("East") || !getFriendRegion("normal").equals("East East")
                            || !getFriendRegion("spaces").equals(" West  海")) throw new AssertionError("contact LV contract");
                        if (getGroupMemberGender("non-empty", "normal") != 2
                            || !getGroupMemberProvince("r@chatroom", "normal").equals("East")
                            || !getGroupMemberCity("r@im.chatroom", "spaces").equals("海")
                            || !getGroupMemberRegion("r@chatroom", "account").equals("Lake")) throw new AssertionError("member aliases");
                        if (getFriendGender("short") != 1 || !getFriendProvince("short").isEmpty()
                            || getFriendGender("invalid") != 0 || !getFriendRegion("missing").isEmpty()
                            || !getFriendCity("null-blob").isEmpty()) throw new AssertionError("partial and unavailable LV");
                    }
                    String profile(value) { return getFriendRegion(value); }
                    """);
            HostScriptChecks.awaitRunning(owner, errors);
            var data = bindTestDirectory(owner);
            work(owner, () -> {
                owner.invoke("empty", null, true, 2000);
                check(queries.get() == 0 && db.accountReads == 0);
                owner.invoke("fields", null, true, 2000);
                check(queries.get() == 18 && db.accountReads == 36 && db.closes == 54);
                self[0] = " not-an-int "; self[1] = null; self[2] = "  City  ";
                check(Integer.valueOf(0).equals(data.plProfileField("account", ScriptProfileField.GENDER)));
                check("City".equals(owner.invoke("profile", "account", true, 2000)));
                self[1] = "x".repeat(4097);
                expect("Contact profile text capacity", () -> data.plProfileField("account", ScriptProfileField.PROVINCE));
                check("  City  ".equals(data.plProfileField("account", ScriptProfileField.CITY)));
                check("East East".equals(data.plProfileField("max-input", ScriptProfileField.REGION)));
                expect("Contact profile input capacity", () -> data.plProfileField("big-input", ScriptProfileField.GENDER));
                check("x".repeat(4096).equals(data.plProfileField("max-text", ScriptProfileField.PROVINCE)));
                expect("Contact profile text capacity", () -> data.plProfileField("max-text", ScriptProfileField.REGION));
                expect("Contact profile text capacity", () -> data.plProfileField("big-text", ScriptProfileField.PROVINCE));
                expect("Database or account changed during operation", () -> data.plProfileField("changes-account", ScriptProfileField.CITY));
                db.accountValue = "account";
                check(db.closes == db.accountReads + queries.get());
            });
            int prior = queries.get();
            reject(() -> owner.synchronous("profile", "normal"));
            check(queries.get() == prior);
            work(owner, () -> {
                expect("Database or account changed during operation", () -> data.plProfileField("changes-db", ScriptProfileField.GENDER));
                check(db.closes == db.accountReads + queries.get());
            });
            check(errors.isEmpty());
        } finally {
            gp0.j1.STORE.f = previous;
            owner.close();
            HostScriptChecks.awaitOwnerExit(owner);
        }
        System.out.println("PASS PL profile fields: eight signatures, self columns and raw contact LV, region distinction, capacities, Cursor/owner/account/DB (DB doubles)");
    }
}
