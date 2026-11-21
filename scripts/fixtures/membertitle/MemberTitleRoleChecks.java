package com.nice.mm.core.membertitle;

import com.nice.mm.core.membertitle.MemberTitleModel.Role;
import com.nice.mm.runtime.host.membertitle.MemberTitleRoles;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/** Exercises the production decoder with generated roomdata bytes. */
public final class MemberTitleRoleChecks {
    private static final long ADMIN = 0x800L;

    public static void main(String[] args) {
        verifiesSourceRoleRules();
        rejectsMalformedData();
        enforcesCapacity();
        verifiesDetachedSnapshots();
        System.out.println("PASS member-title roomdata roles, malformed inputs, capacity and immutable result");
    }

    private static void verifiesSourceRoleRules() {
        byte[] room = concat(
                varintField(2, 9), message(4, new byte[] {2, 4, 6}),
                member("wxid_owner", ADMIN | 0x400),
                member("   wxid_admin\t", ADMIN | 1),
                member("12@openim", ADMIN),
                member("wxid_regular", 0x400),
                member("wxid_demoted", ADMIN), member("wxid_demoted", 0),
                member("wxid_promoted", 0), member("wxid_promoted", ADMIN),
                member("123@chatroom", ADMIN),
                message(1, concat(varintField(3, ADMIN), message(2, new byte[] {1}))),
                fixedField(5, 1, 8), fixedField(6, 5, 4));
        MemberTitleRoles roles = MemberTitleRoles.parse("  wxid_owner  ", room);
        check(roles.role("wxid_owner") == Role.OWNER, "roomowner wins over admin bit");
        check(roles.role("wxid_admin") == Role.ADMIN, "trim native username and read bit in combined flags");
        check(roles.role("12@openim") == Role.ADMIN, "OpenIM member");
        check(roles.role("wxid_regular") == Role.MEMBER, "non-admin room flag");
        check(roles.role("wxid_demoted") == Role.MEMBER, "last repeated member record demotes");
        check(roles.role("wxid_promoted") == Role.ADMIN, "last repeated member record promotes");
        check(!roles.administrators().contains("123@chatroom") && !roles.administrators().contains(""),
                "exclude invalid identities from snapshot");
        check(roles.role("wxid_unknown") == Role.MEMBER, "unknown valid member remains a regular member");
        check(MemberTitleRoles.parse("wxid_owner", null).role("wxid_owner") == Role.OWNER, "owner without blob");
        check(MemberTitleRoles.parse(null, new byte[0]).role("") == Role.MEMBER, "blank owner cannot match blank member");
        check(MemberTitleRoles.parse(null, null).role(null) == Role.MEMBER, "null member has no privileged role");
    }

    private static void rejectsMalformedData() {
        byte[] invalidUtf8 = new byte[] {(byte) 0xC3, 0x28};
        byte[] unterminated = new byte[10];
        Arrays.fill(unterminated, (byte) 0x80);
        byte[] overflowing = unterminated.clone();
        overflowing[9] = 2;
        for (byte[] invalid : new byte[][] {
                {0}, {10, 4, 1}, {10, (byte) 0x80}, {11}, {9, 1}, {13, 2},
                unterminated, overflowing, concat(new byte[] {10}, overflowing),
                message(1, concat(message(1, invalidUtf8), varintField(3, ADMIN))),
                message(1, new byte[] {10, 4, 'a'}),
                message(1, new byte[] {24, (byte) 0x80}),
                concat(member("wxid_a", ADMIN), new byte[] {10, 2, 1}),
        }) {
            rejected(() -> MemberTitleRoles.parse("wxid_owner", invalid));
        }
    }

    private static void enforcesCapacity() {
        byte[] member = member("wxid_a", ADMIN);
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        for (int i = 0; i < 5000; i++) data.writeBytes(member);
        check(MemberTitleRoles.parse(null, data.toByteArray()).role("wxid_a") == Role.ADMIN,
                "accept exact member-record limit");
        data.writeBytes(member);
        rejected(() -> MemberTitleRoles.parse(null, data.toByteArray()));
        byte[] full = message(2, new byte[MemberTitleRoles.MAX_BYTES - 4]);
        check(full.length == MemberTitleRoles.MAX_BYTES, "fixture reaches exact byte capacity");
        check(MemberTitleRoles.parse(null, full).administrators().isEmpty(), "accept exact blob limit");
        rejected(() -> MemberTitleRoles.parse(null, new byte[MemberTitleRoles.MAX_BYTES + 1]));
    }

    private static void verifiesDetachedSnapshots() {
        Set<String> mutable = new HashSet<>();
        mutable.add("wxid_admin");
        MemberTitleRoles roles = new MemberTitleRoles("wxid_owner", mutable);
        mutable.clear();
        check(roles.role("wxid_admin") == Role.ADMIN, "snapshot detaches caller-owned set");
        check(roles.retainedBytes() > new MemberTitleRoles("wxid_owner", Set.of()).retainedBytes(),
                "weight accounts for retained administrator identities");
        try {
            roles.administrators().clear();
            throw new AssertionError("administrator set is mutable");
        } catch (UnsupportedOperationException expected) { }
    }

    private static byte[] member(String id, long flags) {
        return message(1, concat(message(1, id.getBytes(StandardCharsets.UTF_8)),
                message(2, "展示名".getBytes(StandardCharsets.UTF_8)), varintField(3, flags), varintField(6, 123)));
    }

    private static byte[] message(int field, byte[] data) {
        return concat(varint((field << 3) | 2), varint(data.length), data);
    }

    private static byte[] varintField(int field, long value) {
        return concat(varint(field << 3), varint(value));
    }

    private static byte[] fixedField(int field, int wireType, int bytes) {
        return concat(varint((field << 3) | wireType), new byte[bytes]);
    }

    private static byte[] varint(long value) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        while ((value & ~0x7FL) != 0) {
            out.write((int) (value & 0x7F) | 0x80);
            value >>>= 7;
        }
        out.write((int) value);
        return out.toByteArray();
    }

    private static byte[] concat(byte[]... chunks) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (byte[] chunk : chunks) out.writeBytes(chunk);
        return out.toByteArray();
    }

    private static void check(boolean result, String message) {
        if (!result) throw new AssertionError(message);
    }

    private static void rejected(Runnable operation) {
        try { operation.run(); }
        catch (IllegalArgumentException expected) { return; }
        throw new AssertionError("malformed roomdata produced a snapshot");
    }

    private MemberTitleRoleChecks() { }
}
