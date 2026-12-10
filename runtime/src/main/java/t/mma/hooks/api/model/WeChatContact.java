package t.mma.hooks.api.model;

/** Script contact value. It does not hold a row, database, Context or live host object. */
public final class WeChatContact {
    public final String wxId, nickname, customWxId, remarkName, avatarUrl, avatarBackupUrl;
    public final String encryptedUsername, province, city;
    public final int gender, type;

    public WeChatContact(String wxId, String nickname, String customWxId, String remarkName,
                         String avatarUrl, String avatarBackupUrl, String encryptedUsername,
                         String province, String city, int gender, int type) {
        this.wxId = safe(wxId);
        this.nickname = safe(nickname);
        this.customWxId = safe(customWxId);
        this.remarkName = safe(remarkName);
        this.avatarUrl = safe(avatarUrl);
        this.avatarBackupUrl = safe(avatarBackupUrl);
        this.encryptedUsername = safe(encryptedUsername);
        this.province = safe(province);
        this.city = safe(city);
        this.gender = gender;
        this.type = type;
    }

    private static String safe(String input) { return input == null ? "" : input; }
    public String displayName() {
        if (isGroup()) return nickname.isEmpty() ? wxId : nickname;
        if (!remarkName.isEmpty() && !nickname.isEmpty()) return remarkName + " (" + nickname + ")";
        if (!remarkName.isEmpty()) return remarkName;
        return nickname.isEmpty() ? wxId : nickname;
    }
    public String getWxid() { return wxId; }
    public String getWxId() { return wxId; }
    public String getUserName() { return wxId; }
    public String getNickname() { return nickname; }
    public String getNickName() { return nickname; }
    public String getRemarkName() { return remarkName; }
    public String getName() { return displayName(); }
    public String getDisplayName() { return displayName(); }
    public String getAlias() { return customWxId; }
    public String getAvatarUrl() { return avatarUrl; }
    public String getAvatarBackupUrl() { return avatarBackupUrl; }
    public String getEncryptedUsername() { return encryptedUsername; }
    public String getProvince() { return province; }
    public String getCity() { return city; }
    public String getRegion() {
        if (!province.isEmpty() && !city.isEmpty()) return province + " " + city;
        return province.isEmpty() ? city : province;
    }
    public int getGender() { return gender; }
    public int getSex() { return gender; }
    public boolean isGroup() { return wxId.endsWith("@chatroom") || wxId.endsWith("@im.chatroom"); }
    public boolean isOfficialAccount() { return wxId.startsWith("gh_"); }
    public boolean isFriend() { return !isGroup() && !isOfficialAccount() && (type & 1) != 0; }
}
