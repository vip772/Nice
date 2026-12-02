package com.nice.mm.core.realtail;

import java.nio.BufferUnderflowException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;

/** The rcontact.lvbuff prefix used by pl's parseLvContactProfile; no country/SQL-column guesses. */
public record GroupRealNameTailContactProfile(int gender, String province, String city) {
    public static final int MAX_LV_BYTES = 256 * 1024;
    public static final GroupRealNameTailContactProfile EMPTY =
            new GroupRealNameTailContactProfile(0, "", "");

    public GroupRealNameTailContactProfile {
        if (province == null) province = "";
        if (city == null) city = "";
    }

    public String region() {
        if (!province.isEmpty() && !city.isEmpty()) return province + " " + city;
        return province.isEmpty() ? city : province;
    }

    public static GroupRealNameTailContactProfile parse(byte[] lvbuff) {
        if (lvbuff == null || lvbuff.length < 2 || lvbuff.length > MAX_LV_BYTES
                || lvbuff[0] != '{' || lvbuff[lvbuff.length - 1] != '}') return EMPTY;
        int gender = 0;
        String province = "";
        String city = "";
        try {
            ByteBuffer input = ByteBuffer.wrap(lvbuff); // Native LV is big endian.
            input.position(1);
            input.getInt();
            gender = input.getInt();
            skipString(input);
            input.getLong();
            input.getInt();
            skipString(input);
            skipString(input);
            input.getInt();
            input.getInt();
            skipString(input);
            skipString(input);
            input.getInt(); // chatRoomNotify, not needed by this consumer.
            input.getInt();
            skipString(input);
            province = readString(input);
            city = readString(input);
        } catch (BufferUnderflowException incomplete) {
            // Keep fields successfully read before the truncation, as the source parser does.
        }
        return new GroupRealNameTailContactProfile(gender, province, city);
    }

    private static int stringLength(ByteBuffer input) {
        int length = Short.toUnsignedInt(input.getShort());
        if (input.remaining() < length) throw new BufferUnderflowException();
        return length;
    }

    private static void skipString(ByteBuffer input) {
        int length = stringLength(input);
        input.position(input.position() + length);
    }

    private static String readString(ByteBuffer input) {
        int length = stringLength(input);
        String value = new String(input.array(), input.position(), length, StandardCharsets.UTF_8);
        input.position(input.position() + length);
        return value;
    }
}
