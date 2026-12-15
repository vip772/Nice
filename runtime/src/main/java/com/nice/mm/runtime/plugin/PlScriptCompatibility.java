package com.nice.mm.runtime.plugin;

import android.app.Application;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Build;
import android.view.Gravity;
import bsh.Interpreter;
import com.nice.mm.core.plugin.PluginCatalog;
import com.nice.mm.runtime.host.HostDirectory.ScriptContactRow;
import com.nice.mm.runtime.host.HostDirectory.ScriptContactText;
import com.nice.mm.runtime.host.HostDirectory.ScriptGroupRow;
import com.nice.mm.runtime.host.HostDirectory.ScriptProfileField;
import com.nice.mm.runtime.host.HostDirectory;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import me.hd.wauxv.data.bean.info.FriendInfo;
import me.hd.wauxv.data.bean.info.GroupInfo;
import t.mma.hooks.api.model.ContactLabelBean;
import t.mma.hooks.api.model.WeChatContact;

/** Opt-in bindings for one trusted host interpreter; never loaded by isolated plugins. */
public final class PlScriptCompatibility {
    private static final String PRELUDE = PlScriptSettings.PRELUDE + PlScriptHttp.PRELUDE + """
            import java.util.function.Consumer;
            void toast(Object message) { __nicePl.toast(message); }
            void notify(String title, String text) { __nicePl.notify(title, text); }
            void sendText(String talker, String content) { __nicePl.sendText(talker, content); }
            void sendText(String talker, String content, Consumer callback) { __nicePl.sendText(talker, content, callback); }
            boolean showModuleDialog(String title, String message) { return __nicePl.showModuleDialog(title, message, null); }
            boolean showModuleDialog(String title, String message, String position) { return __nicePl.showModuleDialog(title, message, position); }
            boolean showModuleConfirmDialog(String title, String message, Consumer callback) { return __nicePl.showModuleConfirmDialog(title, message, null, callback); }
            boolean showModuleConfirmDialog(String title, String message, String position, Consumer callback) { return __nicePl.showModuleConfirmDialog(title, message, position, callback); }
            boolean showModuleInputDialog(String title, String summary, String initialValue, String placeholder, Consumer callback) { return __nicePl.showModuleInputDialog(title, summary, initialValue, placeholder, null, callback); }
            boolean showModuleInputDialog(String title, String summary, String initialValue, String placeholder, String position, Consumer callback) { return __nicePl.showModuleInputDialog(title, summary, initialValue, placeholder, position, callback); }
            boolean showModuleChoiceDialog(String title, String summary, java.util.List choices, Consumer callback) { return __nicePl.showModuleChoiceDialog(title, summary, choices, null, callback); }
            boolean showModuleChoiceDialog(String title, String summary, java.util.List choices, String position, Consumer callback) { return __nicePl.showModuleChoiceDialog(title, summary, choices, position, callback); }
            boolean showModuleMultiChoiceDialog(String title, String summary, java.util.List choices, java.util.Set initialSelected, Consumer callback) { return __nicePl.showModuleMultiChoiceDialog(title, summary, choices, initialSelected, null, callback); }
            boolean showModuleMultiChoiceDialog(String title, String summary, java.util.List choices, java.util.Set initialSelected, String position, Consumer callback) { return __nicePl.showModuleMultiChoiceDialog(title, summary, choices, initialSelected, position, callback); }
            void useCallback(String callbackName, String methodName) { __nicePl.useCallback(callbackName, methodName); }
            void useOnLoad(String methodName) { __nicePl.useCallback("onLoad", methodName); }
            void useOnUnload(String methodName) { __nicePl.useCallback("onUnload", methodName); }
            void useOpenSettings(String methodName) { __nicePl.useCallback("openSettings", methodName); }
            void useOnHandleMsg(String methodName) { __nicePl.useCallback("onHandleMsg", methodName); }
            void delay(long millis, Runnable action) { __nicePl.delay(millis, action); }
            void reloadPlugin() { __nicePl.reloadPlugin(); }
            void loadJava(String path) { __nicePl.loadJava(path); }
            String getLoginWxid() { return __nicePl.getLoginWxid(); }
            String getLoginAlias() { return __nicePl.getLoginAlias(); }
            String getTargetTalker() { return __nicePl.getTargetTalker(); }
            Object getGroupMemberList(String groupWxid) { return __nicePl.getGroupMemberList(groupWxid); }
            int getGroupMemberCount(String groupWxid) { return __nicePl.getGroupMemberCount(groupWxid); }
            Object getGroupMemberListInfo(String groupWxid) { return __nicePl.getGroupMemberListInfo(groupWxid); }
            String getGroupMemberName(String groupWxid, String memberWxid) { return __nicePl.getGroupMemberName(groupWxid, memberWxid); }
            String getGroupNickName(String groupWxid, String memberWxid) { return __nicePl.getGroupNickName(groupWxid, memberWxid); }
            String getFriendDisplayName(String friendWxid, String groupWxid) { return __nicePl.getFriendDisplayName(friendWxid, groupWxid); }
            String getFriendName(String friendWxid, String groupWxid) { return __nicePl.getFriendName(friendWxid, groupWxid); }
            String getGroupName(String groupWxid) { return __nicePl.getGroupName(groupWxid); }
            String getChatroomName(String chatroomId) { return __nicePl.getGroupName(chatroomId); }
            String getGroupRemarkName(String groupWxid) { return __nicePl.getFriendRemarkName(groupWxid); }
            String getFriendNickName(String friendWxid) { return __nicePl.getFriendNickName(friendWxid); }
            String getFriendRemarkName(String friendWxid) { return __nicePl.getFriendRemarkName(friendWxid); }
            String getFriendName(String friendWxid) { return __nicePl.getFriendName(friendWxid); }
            int getFriendGender(String friendWxid) { return __nicePl.getFriendGender(friendWxid); }
            int getGroupMemberGender(String groupWxid, String memberWxid) { return __nicePl.getFriendGender(__nicePl.roomProfileId(groupWxid, memberWxid)); }
            String getFriendProvince(String friendWxid) { return __nicePl.getFriendProvince(friendWxid); }
            String getGroupMemberProvince(String groupWxid, String memberWxid) { return __nicePl.getFriendProvince(__nicePl.roomProfileId(groupWxid, memberWxid)); }
            String getFriendCity(String friendWxid) { return __nicePl.getFriendCity(friendWxid); }
            String getGroupMemberCity(String groupWxid, String memberWxid) { return __nicePl.getFriendCity(__nicePl.roomProfileId(groupWxid, memberWxid)); }
            String getFriendRegion(String friendWxid) { return __nicePl.getFriendRegion(friendWxid); }
            String getGroupMemberRegion(String groupWxid, String memberWxid) { return __nicePl.getFriendRegion(__nicePl.roomProfileId(groupWxid, memberWxid)); }
            String getAvatarUrl(String username) { return __nicePl.getAvatarUrl(username, true); }
            String getAvatarUrl(String username, boolean isBigHeadImg) { return __nicePl.getAvatarUrl(username, isBigHeadImg); }
            import t.mma.hooks.api.model.ContactLabelBean;
            java.util.List getContactLabelList() { return __nicePl.getContactLabelList(); }
            java.util.List getContactLabelListInfo() { return __nicePl.getContactLabelListInfo(); }
            java.util.List getContactByLabelId(String labelId) { return __nicePl.getContactByLabelId(labelId); }
            java.util.List getContactByLabelName(String labelName) { return __nicePl.getContactByLabelName(labelName); }
            import me.hd.wauxv.data.bean.info.FriendInfo;
            import t.mma.hooks.api.model.WeChatContact;
            import me.hd.wauxv.data.bean.info.GroupInfo;
            Object getGroupList() { return __nicePl.getGroupList(); }
            Object getGroupListInfo() { return __nicePl.getGroupListInfo(); }
            Object getFriendList() { return __nicePl.getFriendList(); }
            Object getFriendListInfo() { return __nicePl.getFriendListInfo(); }
            Object getOfficialList() { return __nicePl.getOfficialList(); }
            int getUnreadCount(String talker) { return __nicePl.getUnreadCount(talker); }
            int getAllUnreadCount() { return __nicePl.getAllUnreadCount(); }
            Object registerPlusMenu(String title, Object iconOrFront, Consumer callback) { return __nicePl.registerPlusMenuOption(title, iconOrFront, callback); }
            Object registerPlusMenu(String title, String iconPath, boolean front, Consumer callback) { return __nicePl.registerPlusMenu(title, iconPath, front, callback); }
            Object registerPlusMenu(String title, Consumer callback) { return __nicePl.registerPlusMenu(title, null, false, callback); }
            Object registerMessageMenu(String title, Object iconOrFront, Consumer callback) { return __nicePl.registerMessageMenuOption(title, iconOrFront, callback); }
            Object registerMessageMenu(String title, String iconPath, boolean front, Consumer callback) { return __nicePl.registerMessageMenu(title, iconPath, front, callback); }
            Object registerMessageMenu(String title, Consumer callback) { return __nicePl.registerMessageMenu(title, null, false, callback); }
            void removeMenu(Object handle) { __nicePl.removeMenu(handle); }
            Object getFavoriteList(int limit) { return __nicePl.getFavoriteList(limit); }
            Object getFavorite(long localId) { return __nicePl.getFavorite(localId); }
            Class findClass(String className) { return nice.findClass(className); }
            int getFileType(String filePath) { return audio.getFileType(filePath); }
            java.util.Map getAudioInfo(String filePath) { return audio.getAudioInfo(filePath); }
            long getDuration(String filePath) { return audio.getDuration(filePath); }
            long getDurationLimited(String filePath) { return audio.getDurationLimited(filePath); }
            String getErrorMessage(int code) { return audio.getErrorMessage(code); }
            int decodeAacFile(String aacPath, String pcmPath) { return audio.decodeAacFile(aacPath, pcmPath); }
            int aacToPcm(String aacPath, String pcmPath) { return audio.aacToPcm(aacPath, pcmPath); }
            int m4aToPcm(String m4aPath, String pcmPath) { return audio.m4aToPcm(m4aPath, pcmPath); }
            int decodeM4aFile(String m4aPath, String pcmPath) { return audio.decodeM4aFile(m4aPath, pcmPath); }
            int encodePcmToAac(String pcmPath, String aacPath, int sampleRate, int channels) { return audio.encodePcmToAac(pcmPath, aacPath, sampleRate, channels); }
            int pcmToAac(String pcmPath, String aacPath, int sampleRate, int channels) { return audio.pcmToAac(pcmPath, aacPath, sampleRate, channels); }
            int encodePcmToM4a(String pcmPath, String m4aPath, int sampleRate, int channels) { return audio.encodePcmToM4a(pcmPath, m4aPath, sampleRate, channels); }
            int pcmToM4a(String pcmPath, String m4aPath, int sampleRate, int channels) { return audio.pcmToM4a(pcmPath, m4aPath, sampleRate, channels); }
            int mp4ToAac(String mp4Path, String aacPath, int hz) { return audio.mp4ToAac(mp4Path, aacPath, hz); }
            int mp4ToM4a(String mp4Path, String m4aPath, int hz) { return audio.mp4ToM4a(mp4Path, m4aPath, hz); }
            int m4aToAac(String m4aPath, String aacPath, int hz) { return audio.m4aToAac(m4aPath, aacPath, hz); }
            int m4aToM4a(String m4aPath, String m4aPathOut, int hz) { return audio.m4aToM4a(m4aPath, m4aPathOut, hz); }
            """;
    private final PluginApi api;
    private final PlChatTarget chatTarget;
    private final PlScriptText textSender;
    private final String noticePrefix;

    private PlScriptCompatibility(PluginApi api, String name) {
        this.api = api;
        textSender = new PlScriptText(api.owner, api.data());
        chatTarget = new PlChatTarget(api.owner.application.getClassLoader(), api.owner.feature.hostProfile());
        noticePrefix = "[" + name + "] ";
    }

    static void install(Interpreter interpreter, PluginApi api, PluginCatalog.Entry entry, String moduleVersion) throws Exception {
        // Not a Nice API method: an older host stops at the marker instead of running half a script.
        api.owner.requireWorker();
        String name = entry == null || PlScriptSettings.isBlank(entry.name()) ? api.owner.id : entry.name();
        String updateTime = entry == null ? "" : entry.updateTime();
        if (updateTime == null) throw new IllegalArgumentException("Plugin updateTime capacity");
        interpreter.set("pluginDir", api.owner.plSourceDirectory().toString());
        interpreter.set("pluginName", name);
        interpreter.set("pluginAuthor", entry == null ? "" : entry.author());
        interpreter.set("pluginVersion", entry == null ? "" : entry.version());
        interpreter.set("pluginUpdateTime", updateTime);
        Application app = api.owner.application;
        interpreter.set("processName", app.getPackageName());
        interpreter.set("pluginProcess", "main");
        interpreter.set("isMainProcess", true);
        interpreter.set("isAppBrandProcess", false);
        bindHostVersion(interpreter, app);
        api.owner.requireEnteredWorker();
        String clientVersion = PlClientVersion.read(app, api.owner::check);
        api.owner.check();
        interpreter.set("hostVerClient", clientVersion);
        interpreter.set("moduleVer", moduleVersion);
        interpreter.set("startedAt", new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date()));
        interpreter.set("__nicePl", new PlScriptCompatibility(api, name));
        interpreter.set("__nicePlHttp", new PlScriptHttp(api));
        PlScriptAudio audio = new PlScriptAudio(api);
        interpreter.set("audio", audio);
        interpreter.set("audioBridge", audio);
        PlScriptSettings.bind(interpreter, api);
        interpreter.eval(PRELUDE);
    }

    @SuppressWarnings("deprecation") // PackageInfo exposes only this field before API 28.
    private static void bindHostVersion(Interpreter interpreter, Application app) throws Exception {
        String name = "";
        long code = 0L;
        try {
            PackageInfo info = app.getPackageManager().getPackageInfo(app.getPackageName(), 0);
            if (info != null) {
                if (info.versionName != null) name = info.versionName;
                code = Build.VERSION.SDK_INT >= 28 ? info.getLongVersionCode() : info.versionCode;
            }
        } catch (PackageManager.NameNotFoundException unavailable) { /* PL exposes empty name and zero code. */ }
        interpreter.set("hostVerName", name);
        interpreter.set("hostVerCode", code);
    }

    public void notify(String title, String text) { api.plNotify(title, text); }

    public void sendText(String talker, String content) { textSender.send(talker, content); }

    public void sendText(String talker, String content, Consumer<?> callback) throws Exception {
        textSender.sendAsync(talker, content, callback);
    }

    public void useCallback(String callbackName, String methodName) throws Exception {
        api.owner.definePlAlias(callbackName, methodName);
    }

    public void delay(long millis, Runnable action) throws Exception {
        api.owner.schedulePlDelay(millis, action);
    }

    public void reloadPlugin() { api.owner.requestPlReload(); }

    public void loadJava(String path) throws Exception { api.owner.loadPlLibrary(path); }

    public String getLoginWxid() throws Exception { return trimSpaces(api.data().plLoginWxid()); }
    public String getLoginAlias() throws Exception { return api.data().plLoginAlias(); }

    public String getTargetTalker() throws Exception { return api.ui().plTalker(chatTarget); }

    public List<String> getGroupMemberList(String id) throws Exception { return api.data().plGroupMemberList(id); }
    public int getGroupMemberCount(String id) throws Exception { return api.data().plGroupMemberCount(id); }
    public List<Map<String, Object>> getGroupMemberListInfo(String room) throws Exception {
        return api.data().plGroupMemberDetails(room);
    }
    public String getGroupMemberName(String room, String member) throws Exception {
        return api.data().plRoomName(room, member, com.nice.mm.runtime.host.HostDirectory.ScriptRoomName.GROUP_MEMBER);
    }
    public String getGroupNickName(String room, String member) throws Exception {
        return api.data().plRoomName(room, member, com.nice.mm.runtime.host.HostDirectory.ScriptRoomName.GROUP_NICK);
    }
    public String getFriendDisplayName(String member, String room) throws Exception {
        return api.data().plRoomName(room, member, com.nice.mm.runtime.host.HostDirectory.ScriptRoomName.FRIEND_DISPLAY);
    }
    public String getFriendName(String member, String room) throws Exception {
        return api.data().plRoomName(room, member, com.nice.mm.runtime.host.HostDirectory.ScriptRoomName.FRIEND_NAME);
    }
    public String getGroupName(String id) throws Exception {
        return api.data().plContactName(id, ScriptContactText.CHATROOM_NAME);
    }
    public String getFriendNickName(String id) throws Exception {
        return api.data().plContactName(id, ScriptContactText.NICKNAME);
    }
    public String getFriendRemarkName(String id) throws Exception {
        return api.data().plContactName(id, ScriptContactText.REMARK);
    }
    public String getFriendName(String id) throws Exception {
        return api.data().plContactName(id, ScriptContactText.FRIEND_NAME);
    }

    public int getFriendGender(String id) throws Exception {
        return (Integer) api.data().plProfileField(id, ScriptProfileField.GENDER);
    }
    public String getFriendProvince(String id) throws Exception {
        return (String) api.data().plProfileField(id, ScriptProfileField.PROVINCE);
    }
    public String getFriendCity(String id) throws Exception {
        return (String) api.data().plProfileField(id, ScriptProfileField.CITY);
    }
    public String getFriendRegion(String id) throws Exception {
        return (String) api.data().plProfileField(id, ScriptProfileField.REGION);
    }
    public String roomProfileId(String group, String member) {
        return group == null || PlScriptSettings.isBlank(group) ? null : member;
    }

    public String getAvatarUrl(String id, boolean big) throws Exception {
        return api.data().plAvatarUrl(id, big);
    }

    public List<ContactLabelBean> getContactLabelList() throws Exception {
        return api.data().plContactLabels(row -> new ContactLabelBean(row.id(), row.name(), row.members()));
    }
    public List<java.util.Map<String, Object>> getContactLabelListInfo() throws Exception {
        return api.data().plContactLabels(row -> {
            var item = new java.util.LinkedHashMap<String, Object>();
            item.put("labelId", row.id());
            item.put("id", row.id());
            item.put("labelName", row.name());
            item.put("name", row.name());
            item.put("userNameList", row.members());
            item.put("usernameList", row.members());
            item.put("contactList", row.members());
            return item;
        });
    }

    public List<String> getContactByLabelId(String labelId) throws Exception {
        return api.data().plContactLabelMembers(labelId, false);
    }
    public List<String> getContactByLabelName(String labelName) throws Exception {
        return api.data().plContactLabelMembers(labelName, true);
    }

    public List<FriendInfo> getFriendList() throws Exception {
        return api.data().plContactList(false, true, row -> new FriendInfo(row.id(), row.nickname(), row.remark(),
                row.alias(), row.avatar(), row.backupAvatar(), row.encryptedId(), row.profile().province(),
                row.profile().city(), row.profile().gender(), row.type()));
    }

    public List<Map<String, Object>> getFriendListInfo() throws Exception {
        return api.data().plContactList(false, false, row -> {
            WeChatContact value = contactValue(row);
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("wxid", value.wxId);
            item.put("nickname", value.nickname);
            item.put("remarkName", value.remarkName);
            item.put("displayName", value.displayName());
            item.put("customWxId", value.customWxId);
            item.put("gender", value.gender);
            item.put("province", value.province);
            item.put("city", value.city);
            item.put("region", value.getRegion());
            item.put("avatarUrl", value.avatarUrl);
            item.put("avatarBackupUrl", value.avatarBackupUrl);
            item.put("type", value.type);
            return item;
        });
    }

    public List<WeChatContact> getOfficialList() throws Exception {
        return api.data().plContactList(true, true, PlScriptCompatibility::contactValue);
    }

    private static WeChatContact contactValue(ScriptContactRow row) {
        return new WeChatContact(row.id(), row.nickname(), row.alias(), row.remark(), row.avatar(), row.backupAvatar(),
                row.encryptedId(), row.profile().province(), row.profile().city(), row.profile().gender(), row.type());
    }

    public List<GroupInfo> getGroupList() throws Exception {
        return api.data().plGroupList(row -> {
            String name = groupName(row);
            return new GroupInfo(row.id(), name, row.nickname().isEmpty() ? name : row.nickname(), row.remark(),
                    row.owner(), row.memberIds(), row.rawDisplayNames());
        });
    }

    public List<Map<String, Object>> getGroupListInfo() throws Exception {
        return api.data().plGroupList(row -> {
            String name = groupName(row);
            String remark = row.remark();
            String display = !PlScriptSettings.isBlank(remark) && !remark.equals(name)
                    ? PlScriptSettings.isBlank(name) ? remark : remark + " (" + name + ")"
                    : !name.isEmpty() ? name : !remark.isEmpty() ? remark : row.id();
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("roomId", row.id());
            item.put("name", name);
            item.put("nickname", row.nickname().isEmpty() ? name : row.nickname());
            item.put("remarkName", remark);
            item.put("displayName", display);
            item.put("owner", row.owner());
            item.put("memberCount", row.memberIds().size());
            item.put("memberList", row.memberIds());
            item.put("rawDisplayNames", row.rawDisplayNames());
            return item;
        });
    }

    private static String groupName(ScriptGroupRow row) {
        // The LIKE predicate can match noncanonical case; the source display fallback then treats it as a contact.
        if (!HostDirectory.isScriptChatroom(row.id()) && !row.remark().isEmpty()) {
            return row.nickname().isEmpty() ? row.remark() : row.remark() + " (" + row.nickname() + ")";
        }
        return row.nickname().isEmpty() ? row.id() : row.nickname();
    }

    public int getUnreadCount(String talker) throws Exception { return api.data().plUnreadCount(talker); }
    public int getAllUnreadCount() throws Exception { return api.data().plAllUnreadCount(); }
    public Object registerPlusMenu(String title, String iconPath, boolean front, java.util.function.Consumer<?> callback)
            throws Exception {
        return api.registerPlPlusMenu(title, iconPath, front, callback);
    }
    /** BeanShell can coerce String to boolean when a Consumer proxy needs a conversion too. */
    public Object registerPlusMenuOption(String title, Object iconOrFront, Consumer<?> callback) throws Exception {
        Object option = bsh.Primitive.unwrap(iconOrFront);
        if (option instanceof Boolean front) return registerPlusMenu(title, null, front, callback);
        if (option == null || option instanceof String) return registerPlusMenu(title, (String) option, false, callback);
        throw new IllegalArgumentException("PL plus-menu expects a path or front flag");
    }
    public Object registerMessageMenu(String title, String iconPath, boolean front, Consumer<?> callback) throws Exception {
        return api.registerPlMessageMenu(title, iconPath, front, callback);
    }

    public Object registerMessageMenuOption(String title, Object iconOrFront, Consumer<?> callback) throws Exception {
        Object option = bsh.Primitive.unwrap(iconOrFront);
        if (option instanceof Boolean front) return registerMessageMenu(title, null, front, callback);
        if (option == null || option instanceof String) return registerMessageMenu(title, (String) option, false, callback);
        throw new IllegalArgumentException("PL message menu option");
    }

    public void removeMenu(Object handle) { api.removePlMenu(handle); }

    public List<Map<String, Object>> getFavoriteList(int limit) throws Exception { return api.data().plFavoriteList(limit); }
    public Map<String, Object> getFavorite(long localId) throws Exception { return api.data().plFavorite(localId); }

    public boolean showModuleDialog(String title, String message, String position) {
        return api.ui().plNotice(title == null ? "" : title, message == null ? "" : message, dialogGravity(position));
    }

    public boolean showModuleConfirmDialog(String title, String message, String position, Consumer<?> callback) throws Exception {
        return api.ui().plConfirm(text(title), text(message), dialogGravity(position), api.owner.capturePlDialog(callback, Boolean.class));
    }

    public boolean showModuleInputDialog(String title, String summary, String initial, String placeholder,
                                         String position, Consumer<?> callback) throws Exception {
        String initialText = text(initial);
        if (initialText.length() > PluginUi.PL_INPUT_CHARS) initialText = initialText.substring(0, PluginUi.PL_INPUT_CHARS);
        String hint = text(placeholder);
        if (hint.length() > PluginUi.PL_INPUT_CHARS) throw new IllegalArgumentException("Input hint capacity");
        return api.ui().plInput(text(title), text(summary), initialText, hint, dialogGravity(position),
                api.owner.capturePlDialog(callback, String.class));
    }

    public boolean showModuleChoiceDialog(String title, String summary, List<?> choices, String position,
                                          Consumer<?> callback) throws Exception {
        String[] labels = choiceLabels(choices);
        return labels.length != 0 && api.ui().plChoice(text(title), text(summary), labels, dialogGravity(position),
                api.owner.capturePlDialog(callback, Integer.class));
    }

    public boolean showModuleMultiChoiceDialog(String title, String summary, List<?> choices, Set<?> initial,
                                               String position, Consumer<?> callback) throws Exception {
        String[] labels = choiceLabels(choices);
        if (labels.length == 0) return false;
        var selected = new LinkedHashSet<Integer>();
        if (initial != null) {
            int examined = 0;
            for (Object value : initial) {
                if (++examined > PluginUi.CHOICE_ITEMS) throw new IllegalArgumentException("Initial selection capacity");
                if (value instanceof Number number) {
                    int index = number.intValue();
                    if (index >= 0 && index < labels.length) selected.add(index);
                }
            }
        }
        return api.ui().plMultiChoice(text(title), text(summary), labels, selected, dialogGravity(position),
                api.owner.capturePlDialog(callback, Set.class));
    }

    private static String[] choiceLabels(List<?> choices) {
        if (choices == null) return new String[0];
        var labels = new ArrayList<String>();
        for (Object value : choices) {
            if (labels.size() == PluginUi.CHOICE_ITEMS) throw new IllegalArgumentException("Choice capacity");
            String label = value == null ? "" : text(value.toString());
            if (label.length() > PluginUi.CHOICE_CHARS) throw new IllegalArgumentException("Choice text");
            labels.add(label);
        }
        return labels.toArray(String[]::new);
    }

    private static String text(String value) { return value == null ? "" : value; }

    static int dialogGravity(String position) {
        if (position == null || position.length() > 64) return Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        return switch (trimSpaces(position).toLowerCase(Locale.US)) {
            case "top", "顶部", "上方" -> Gravity.TOP | Gravity.CENTER_HORIZONTAL;
            case "center", "centre", "middle", "居中", "中间" -> Gravity.CENTER;
            default -> Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        };
    }

    static String trimSpaces(String value) {
        int start = 0, end = value.length();
        while (start < end && pathSpace(value.charAt(start))) start++;
        while (end > start && pathSpace(value.charAt(end - 1))) end--;
        return value.substring(start, end);
    }

    private static boolean pathSpace(char value) {
        return Character.isWhitespace(value) || Character.isSpaceChar(value);
    }

    public void toast(Object message) {
        PluginUi ui = api.ui();
        String text = String.valueOf(message);
        if (text == null) text = "null";
        if (text.length() > PluginUi.NOTICE_CHARS - noticePrefix.length())
            throw new IllegalArgumentException("Notice capacity");
        ui.toast(noticePrefix + text);
    }
}
