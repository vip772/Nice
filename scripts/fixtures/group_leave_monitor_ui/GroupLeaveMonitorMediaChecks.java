import com.nice.mm.core.feature.GroupLeaveMonitorSettings;
import com.nice.mm.runtime.config.GroupLeaveMonitorMedia;
import java.io.IOException;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

public final class GroupLeaveMonitorMediaChecks {
  private static final String PREFIX = "group_leave_monitor.";
  private static int assertions;
  private static void check(boolean condition, String what) {
    assertions++;
    if (!condition) throw new AssertionError(what);
  }
  private static void accept(Map<String,Object> m) throws Exception {
    GroupLeaveMonitorMedia.validateConfiguration(m);
    assertions++;
  }
  private static void reject(Map<String,Object> m, String what) throws Exception {
    try { GroupLeaveMonitorMedia.validateConfiguration(m); throw new AssertionError("accepted " + what); }
    catch (IOException expected) { assertions++; }
  }
  private static Map<String,Object> config() {
    Map<String,Object> m = new LinkedHashMap<>();
    m.put(PREFIX + "group_overrides", "{}");
    m.put(PREFIX + "reply_templates", "[]");
    m.put(PREFIX + "reply_template_bindings", "[]");
    return m;
  }
  private static String groups(int start, int count) {
    StringBuilder value = new StringBuilder();
    for (int i=start;i<start+count;i++) {
      if (!value.isEmpty()) value.append('|');
      value.append('g').append(i);
    }
    return value.toString();
  }
  private static JSONObject template(String field, Object value) throws org.json.JSONException {
    return new JSONObject().put("id", "test").put("name", "test").put(field, value);
  }
  private static void nestedField(String field, Object valid, Object invalid, String what) throws Exception {
    Map<String,Object> m = config();
    JSONObject override = new JSONObject().put(field, valid);
    JSONObject overrides = new JSONObject().put("room@chatroom", override);
    m.put(PREFIX + "group_overrides", overrides);
    String before = overrides.toString();
    accept(m);
    check(before.equals(overrides.toString()), "override changed: " + what);
    override.put(field, invalid);
    reject(m, "override " + what);
    m = config();
    JSONObject item = template(field, valid);
    JSONArray templates = new JSONArray().put(item);
    m.put(PREFIX + "reply_templates", templates);
    before = templates.toString();
    accept(m);
    check(before.equals(templates.toString()), "template changed: " + what);
    item.put(field, invalid);
    reject(m, "template " + what);
  }
  public static void main(String[] args) throws Exception {
    Map<String,Object> m = config();
    m.put(PREFIX + "notice_groups", groups(0,512)); accept(m);
    m.put(PREFIX + "notice_groups", groups(0,513)); reject(m, "513th list group");

    String[] lists = {"notice_groups", "listen_groups", "join_disabled_groups", "left_disabled_groups"};
    m = config();
    for (int i=0;i<lists.length;i++) m.put(PREFIX + lists[i], groups(i*128,128));
    accept(m);
    JSONObject overrides = new JSONObject().put("g511", new JSONObject());
    m.put(PREFIX + "group_overrides", overrides); accept(m);
    overrides.put("g512", new JSONObject()); reject(m, "513th group across four lists plus overrides");
    overrides.remove("g512");
    m.put(PREFIX + "left_disabled_groups", groups(384,129));
    reject(m, "513th group across disjoint lists");

    m = config(); overrides = new JSONObject();
    for (int i=0;i<512;i++) overrides.put("g" + i, new JSONObject());
    for (String list:lists) m.put(PREFIX + list, groups(0,512));
    m.put(PREFIX + "group_overrides", overrides);
    accept(m);
    overrides.put("extra", new JSONObject()); reject(m, "513th distinct override group with complete overlap");
    m = config();
    overrides.remove("extra");
    m.put(PREFIX + "group_overrides", overrides.toString()); accept(m);
    overrides.put("extra", new JSONObject());
    m.put(PREFIX + "group_overrides", overrides.toString()); reject(m, "513th override-only group");

    m = config();
    String favorites = " 9223372036854775807 , 7 | 7 ";
    m.put(PREFIX + "join_favorites", favorites); accept(m);
    check(favorites.equals(m.get(PREFIX + "join_favorites")), "favorites order/duplicates/text changed");
    String sixtyFourFavorites = String.join(",", Collections.nCopies(64, " 7 "));
    m.put(PREFIX + "join_favorites", sixtyFourFavorites); accept(m);
    m.put(PREFIX + "join_favorites", sixtyFourFavorites + "|7"); reject(m, "65th favorite");
    for (String invalid:new String[]{" 0 ", " -1 ", "9223372036854775808", "1 2", "abc"}) {
      m.put(PREFIX + "join_favorites", invalid); reject(m, "invalid favorite " + invalid);
    }
    nestedField("joinFavorites", favorites, " 0 ", "favorite trim/positive long");
    nestedField("leftFavorites", sixtyFourFavorites, sixtyFourFavorites + "|7", "favorite 64/65");

    String sixtyFour = String.join(",", Collections.nCopies(64, "favorite"));
    check(sixtyFour.length() == 575, "real maximum-name sequence length");
    check(GroupLeaveMonitorSettings.MEDIA_SEQUENCE.accepts(sixtyFour), "typed key rejects 64 favorite tokens");
    check(GroupLeaveMonitorSettings.MEDIA_SEQUENCE.accepts("x".repeat(1024)), "typed key rejects 1024 characters");
    check(!GroupLeaveMonitorSettings.MEDIA_SEQUENCE.accepts("x".repeat(1025)), "typed key accepts 1025 characters");
    m = config();
    String sequence = "file,image,file";
    m.put(PREFIX + "media_sequence", sequence); accept(m);
    check(sequence.equals(m.get(PREFIX + "media_sequence")), "sequence order/duplicates changed");
    m.put(PREFIX + "media_sequence", sixtyFour); accept(m);
    m.put(PREFIX + "media_sequence", sixtyFour + ",file"); reject(m, "65th real sequence token");
    m.put(PREFIX + "media_sequence", "x".repeat(1024)); accept(m);
    m.put(PREFIX + "media_sequence", "x".repeat(1025)); reject(m, "1025-character sequence");
    nestedField("mediaSequence", sixtyFour, sixtyFour + ",image", "real sequence 64/65");
    nestedField("mediaSequence", "x".repeat(1024), "x".repeat(1025), "sequence 1024/1025 characters");

    m = config(); String id128 = "x".repeat(128);
    m.put(PREFIX + "reply_templates", new JSONArray().put(new JSONObject().put("id", id128).put("name", "ok")).toString());
    m.put(PREFIX + "reply_template_bindings", new JSONArray().put(new JSONObject().put("groupId", "g").put("label", "g").put("templateId", id128)).toString());
    accept(m);
    m.put(PREFIX + "reply_template_bindings", new JSONArray().put(new JSONObject().put("groupId", "g").put("label", "g").put("templateId", id128 + "x")).toString());
    reject(m, "129-character binding template ID");
    m = config();
    m.put(PREFIX + "reply_templates", new JSONArray().put(new JSONObject().put("id", id128 + "x").put("name", "bad")).toString());
    reject(m, "129-character template ID");
    nestedField("promptDelayMs", 600000, 600001, "stage delay");
    m = config();
    m.put(PREFIX + "reply_templates", new JSONArray().put(template("delaySeconds", 2)).toString());
    reject(m, "template-only initial delay");
    m = config();
    m.put(PREFIX + "group_overrides", new JSONObject().put("room@chatroom", new JSONObject().put("delaySeconds", 2)).toString());
    reject(m, "override-only initial delay");
    check(GroupLeaveMonitorSettings.DELAY_SECONDS.accepts(600), "global initial delay missing");
    check(!GroupLeaveMonitorSettings.DELAY_SECONDS.accepts(601), "global initial delay above 600");

    String reference = "nice-media:" + "a".repeat(64) + ".png";
    nestedField("joinImages", new JSONArray().put(reference), "[]", "nested media array shape");
    m = config(); m.put(PREFIX + "group_overrides", "[]"); reject(m, "array instead of override object");
    System.out.println("PASS " + assertions + " assertions: aggregate distinct groups 512/513 across four lists and override keys; trimmed positive long favorites 64/65 preserving order/duplicates; real favorite media sequence 575 characters and 64/65 tokens global+nested, 1024/1025 character bounds; IDs 128/129; global-only initial delay; nested shapes");
  }
}
