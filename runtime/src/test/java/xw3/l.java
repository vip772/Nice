package xw3;
public final class l {
    public static com.tencent.mm.storage.e9 last;
    public static boolean fail;
    public void a(String talker, String content, String unused) {
        if (fail) throw new IllegalStateException("native");
        try {
            var message = new com.tencent.mm.storage.e9();
            message.field_talker = talker; message.field_content = content; message.field_type = 10000;
            var clock = b41.aa.class.getMethod("n", String.class, long.class);
            message.field_createTime = ((Number) com.nice.mm.runtime.RuntimeHookChecks.nativeFixture(clock, null, new Object[]{talker, 123L})).longValue();
            var insert = com.tencent.mm.storage.f9.class.getMethod("yb", com.tencent.mm.storage.e9.class);
            com.nice.mm.runtime.RuntimeHookChecks.nativeFixture(insert, new com.tencent.mm.storage.f9(), new Object[]{message});
            last = message;
        } catch (Throwable failure) { throw new IllegalStateException(failure); }
    }
}
