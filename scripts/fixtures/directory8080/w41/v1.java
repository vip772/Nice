package w41;

public final class v1 {
    public static String result = "", member, room;
    public static boolean fail;
    public static String m(String user, String group) {
        member = user;
        room = group;
        if (fail) throw new IllegalStateException("fixture member lookup");
        return result;
    }
}
