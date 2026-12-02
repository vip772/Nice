package com.nice.mm.runtime.host.groupleave;

import android.net.Uri;

/** Native custom-link identity, scoped to Nice's group membership notices. */
public final class GroupLeaveLinks {
    public static final String PROFILE_URI_PREFIX = "weixin://weixinhongbao/nice/group_leave_profile/";

    public static String profileUri(String member) {
        if (!GroupLeaveNoticeText.validMember("", member)) throw new IllegalArgumentException("Notice member identity");
        return PROFILE_URI_PREFIX + Uri.encode(member);
    }

    public static String memberIdFromUri(String value) {
        if (value == null || value.length() > 2048 || !value.startsWith(PROFILE_URI_PREFIX)) return "";
        String encoded = value.substring(PROFILE_URI_PREFIX.length());
        if (encoded.indexOf('/') >= 0 || encoded.indexOf('?') >= 0 || encoded.indexOf('#') >= 0) return "";
        String member = Uri.decode(encoded);
        return GroupLeaveNoticeText.validMember("", member) ? member : "";
    }

    private GroupLeaveLinks() { }
}
