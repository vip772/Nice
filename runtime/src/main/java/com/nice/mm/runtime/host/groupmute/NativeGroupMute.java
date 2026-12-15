package com.nice.mm.runtime.host.groupmute;

import com.nice.mm.core.host.HostReflection;
import com.nice.mm.core.host.HostProfile;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;

/** Exact profile contracts checked against native Smali; no guessed fallback names. */
final class NativeGroupMute {
    private static final int MAX_MEMBERS = 5000;
    private static final int MAX_TEXT = 128;
    private final Set<String> inFlight = new HashSet<>();
    final Method contactSync, createdMembers;
    private final Method text, account, members, serverSeconds, service, foundation, contacts, contact, copy;
    private final Method setNotify, save, roomSdk, notifyOperation, execute, repairer, repairerValue;
    private final Field canonical, username, roomData, erased, inRoom, entries;
    private final Field memberAccount, joinTime;
    private final Class<?> foundationType, roomServiceType;
    private final Constructor<?> repairerConfig;
    private final String unavailableBackend;

    record Join(String room, String account) { }

    NativeGroupMute(ClassLoader loader) throws Exception {
        this(loader, HostProfile.V8078_3180);
    }

    NativeGroupMute(ClassLoader loader, HostProfile profile) throws Exception {
        if (!profile.recognized()) throw new IllegalArgumentException("Unsupported new group mute profile");
        boolean modern = profile == HostProfile.V8080_3220;
        Class<?> command = type(loader, modern ? "gd5.rw4" : "pc5.yt4");
        Class<?> roomMembers = type(loader, modern ? "gd5.j00" : "pc5.zz");
        Class<?> member = type(loader, modern ? "gd5.k00" : "pc5.a00");
        Class<?> contactType = type(loader, modern ? "com.tencent.mm.storage.z3" : "com.tencent.mm.storage.y3");
        Class<?> foundationClass = type(loader, "com.tencent.mm.plugin.messenger.foundation.h2");
        Class<?> storageClass = type(loader, modern ? "com.tencent.mm.storage.k4" : "com.tencent.mm.storage.j4");
        foundationType = type(loader, modern ? "gp3.c4" : "tn3.c4");
        roomServiceType = type(loader, modern ? "kg0.e" : "vf0.e");
        unavailableBackend = modern ? "ff5.g" : "pe5.g";
        repairerConfig = type(loader, "com.tencent.mm.repairer.config.profile.RepairerConfigChatroomMuteRefineDefault").getDeclaredConstructor();
        contactSync = method(type(loader, "com.tencent.mm.plugin.messenger.foundation.v"), "b",
                Void.TYPE, true, command, String.class, byte[].class, boolean.class, boolean.class, int.class);
        text = method(type(loader, modern ? "sa1.j1" : "x91.j1"), "g", String.class, true, type(loader, modern ? "gd5.q26" : "pc5.q16"));
        account = method(type(loader, modern ? "w41.z1" : "b41.y1"), "u", String.class, true);
        members = method(type(loader, modern ? "w41.v1" : "b41.u1"), modern ? "n" : "m", List.class, true, String.class);
        createdMembers = method(type(loader, modern ? "w41.v1" : "b41.u1"), modern ? "u" : "t", boolean.class, true,
                String.class, java.util.ArrayList.class, String.class);
        serverSeconds = method(type(loader, modern ? "w41.od" : "b41.md"), "e", int.class, true);
        foundation = method(type(loader, modern ? "zp0.j1" : "gp0.j1"), "v", type(loader, modern ? "eq0.a" : "lp0.a"), true, Class.class);
        service = method(type(loader, modern ? "fi5.n0" : "ph5.n0"), "c", type(loader, modern ? "fi5.m" : "ph5.m"), true, Class.class);
        contacts = method(foundationClass, modern ? "Fj" : "cj", storageClass, false);
        contact = method(storageClass, "e0", contactType, false, String.class);
        copy = method(contactType, "r3", contactType, false);
        setNotify = method(type(loader, "com.tencent.mm.contact.s"), "K2", Void.TYPE, false, int.class);
        save = method(storageClass, "p0", int.class, false, String.class, contactType);
        roomSdk = method(type(loader, modern ? "jg0.e" : "uf0.e"), modern ? "Ej" : "bj", type(loader, modern ? "ff5.f" : "pe5.f"), false, String.class);
        notifyOperation = method(type(loader, modern ? "ff5.f" : "pe5.f"), "h",
                type(loader, "com.tencent.mm.roomsdk.model.factory.a"), false, String.class, int.class, int.class);
        execute = method(type(loader, "com.tencent.mm.roomsdk.model.factory.a"), "b", Void.TYPE, false);
        Class<?> repairerType = type(loader, modern ? "tc2.e" : "lb2.e");
        repairer = method(repairerType, "g", repairerType, true);
        repairerValue = method(repairerType, "c", int.class, false, type(loader, modern ? "ee5.e" : "od5.e"));
        canonical = field(command, modern ? "a2" : "Z1", String.class);
        username = field(command, "d", type(loader, modern ? "gd5.q26" : "pc5.q16"));
        roomData = field(command, modern ? "M1" : "L1", roomMembers);
        erased = field(command, modern ? "j2" : "i2", int.class);
        inRoom = field(command, modern ? "i2" : "h2", int.class);
        entries = field(roomMembers, "e", java.util.LinkedList.class);
        memberAccount = field(member, "d", String.class);
        joinTime = field(member, "v", int.class);

    }

    boolean isRoomCommand(Object command) throws Exception { return group(room(command)); }
    long nowSeconds() throws Exception { return Integer.toUnsignedLong((int) invoke(serverSeconds, null)); }

    Join capture(Object command, long enabledSeconds) throws Exception {
        String room = room(command);
        String self = (String) invoke(account, null);
        if (!group(room) || !bounded(self)) return null;
        boolean incomingSelf = erased.getInt(command) == 1 && inRoom.getInt(command) == 1;
        long joined = 0;
        Object data = roomData.get(command);
        if (data != null) {
            Object raw = entries.get(data);
            if (!(raw instanceof List<?> list) || list.size() > MAX_MEMBERS)
                throw new IllegalStateException("New group mute member capacity");
            for (Object item : list) {
                if (item != null && self.equals(memberAccount.get(item))) {
                    if (erased.getInt(command) != 1) incomingSelf = true;
                    joined = Integer.toUnsignedLong(joinTime.getInt(item));
                    break;
                }
            }
        }
        if (!incomingSelf) return null;
        Object raw = invoke(members, null, room);
        List<?> previous = raw instanceof List<?> list ? list : null;
        if (previous != null && previous.size() > MAX_MEMBERS)
            throw new IllegalStateException("New group mute previous member capacity");
        if (previous != null && previous.contains(self)) return null;
        // An absent/empty old record is UNKNOWN, not evidence of joining.
        // The server's explicit self JoinTime is required in that branch.
        boolean knownAbsent = previous != null && !previous.isEmpty();
        if (joined > 0 && joined < enabledSeconds) return null;
        if (!knownAbsent && joined < enabledSeconds) return null;
        return reserve(room, self);
    }

    Join captureCreated(String room, Object rawMembers, Object owner) throws Exception {
        if (!group(room) || !(rawMembers instanceof List<?> added)) return null;
        String self = (String) invoke(account, null);
        // Four exact callers: successful ordinary/OpenIM create supplies self as
        // owner; both add-other-member scenes supply null. Do not hook qn.o twice.
        if (!bounded(self) || !self.equals(owner)) return null;
        if (added.size() > MAX_MEMBERS)
            throw new IllegalStateException("New group mute create member capacity");
        if (!added.contains(self)) return null;
        Object raw = invoke(members, null, room);
        if (raw instanceof List<?> previous) {
            if (previous.size() > MAX_MEMBERS)
                throw new IllegalStateException("New group mute previous member capacity");
            if (previous.contains(self)) return null;
        }
        return reserve(room, self);
    }

    private Join reserve(String room, String self) {
        synchronized (inFlight) {
            if (inFlight.contains(room)) return null;
            if (inFlight.size() >= 8) throw new IllegalStateException("New group mute in-flight capacity");
            inFlight.add(room);
        }
        return new Join(room, self);
    }

    void release(Join join) { synchronized (inFlight) { inFlight.remove(join.room()); } }

    void apply(Join join, BooleanSupplier active) throws Exception {
        if (!active.getAsBoolean() || !join.account().equals(invoke(account, null))) return;
        Object raw = invoke(members, null, join.room());
        if (!(raw instanceof List<?> current) || current.size() > MAX_MEMBERS || !current.contains(join.account()))
            return; // Native membership update did not persist successfully.
        Object storage = invoke(contacts, invoke(foundation, null, foundationType));
        Object latest = invoke(contact, storage, join.room());
        if (latest == null) throw new IllegalStateException("New group mute contact unavailable");

        Object next = invoke(copy, latest);
        if (next == null) throw new IllegalStateException("New group mute contact copy unavailable");
        Object config = repairerConfig.newInstance();
        int mode = (int) invoke(repairerValue, invoke(repairer, null), config);
        int push = mode == 1 ? 6 : mode == 2 ? 7 : 0;
        Object sdk = invoke(roomSdk, invoke(service, null, roomServiceType), join.room());
        if (sdk == null || sdk.getClass().getName().equals(unavailableBackend))
            throw new IllegalStateException("New group mute native room backend unavailable");
        Object operation = invoke(notifyOperation, sdk, join.room(), 0, push);
        if (operation == null) throw new IllegalStateException("New group mute operation unavailable");
        if (!active.getAsBoolean() || !join.account().equals(invoke(account, null))) return;
        // Native UI order: enqueue the operation, then persist notifyMsg=0.
        // Once admitted, finish this pair if close arrives; entered retains the budget.
        // The native oplog owns server delivery; never retry a possibly submitted operation here.
        invoke(execute, operation);
        invoke(setNotify, next, 0);
        if ((int) invoke(save, storage, join.room(), next) <= 0)
            throw new IllegalStateException("New group mute native contact save failed");
    }

    private String room(Object command) throws Exception {
        String value = (String) canonical.get(command);
        return value == null || value.isEmpty() ? (String) invoke(text, null, username.get(command)) : value;
    }

    private static boolean bounded(String value) { return value != null && !value.isBlank() && value.length() <= MAX_TEXT; }
    static boolean group(String value) {
        return bounded(value) && (value.endsWith("@chatroom") || value.endsWith("@im.chatroom"));
    }
    private static Class<?> type(ClassLoader loader, String name) throws ClassNotFoundException {
        return Class.forName(name, false, loader);
    }
    private static Field field(Class<?> owner, String name, Class<?> expected) throws Exception {
        Field result = HostReflection.findField(owner, name);
        if (result.getType() != expected || Modifier.isStatic(result.getModifiers()))
            throw new NoSuchFieldException("New group mute field contract");
        return result;
    }
    private static Method method(Class<?> owner, String name, Class<?> result, boolean isStatic,
                                 Class<?>... parameters) throws Exception {
        Method found = HostReflection.findMethod(owner, name, parameters);
        if (found.getReturnType() != result || Modifier.isStatic(found.getModifiers()) != isStatic)
            throw new NoSuchMethodException("New group mute method contract");
        return found;
    }
    private static Object invoke(Method method, Object receiver, Object... arguments) throws Exception {
        return HostReflection.invoke(method, receiver, arguments);
    }
}
