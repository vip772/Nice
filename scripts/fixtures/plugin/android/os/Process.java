package android.os;public final class Process{public static volatile int kills;public static int myPid(){return 7;}public static void killProcess(int pid){kills++;}}
