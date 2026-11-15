package com.nice.mm.core.feature;

import java.util.List;

/** The original nine game assets and protocol values. */
public final class GameEmojiResults {
    public static final int RPS = 1;
    public static final int DICE = 2;
    public record Result(int value, String label, String md5, int size, String fileName) { }
    private static final List<Result> RPS_RESULTS = List.of(
            new Result(1, "剪刀", "514914788fc461e7205bf0b6ba496c49", 2782, "jsb_j.png"),
            new Result(2, "石头", "f790e342a02e0f99d34b316547f9aeab", 2278, "jsb_s.png"),
            new Result(3, "布", "091577322c40c05aa3dd701da29d6423", 3612, "jsb_b.png"));
    private static final List<Result> DICE_RESULTS = List.of(
            new Result(1, "1 点", "da1c289d4e363f3ce1ff36538903b92f", 2342, "dice_1.png"),
            new Result(2, "2 点", "9e3f303561566dc9342a3ea41e6552a6", 2278, "dice_2.png"),
            new Result(3, "3 点", "dbcc51db2765c1d0106290bae6326fc4", 2404, "dice_3.png"),
            new Result(4, "4 点", "9a21c57defc4974ab5b7c842e3232671", 2422, "dice_4.png"),
            new Result(5, "5 点", "3a8e16d650f7e66ba5516b2780512830", 2538, "dice_5.png"),
            new Result(6, "6 点", "5ba8e9694b853df10b9f2a77b312cc09", 2536, "dice_6.png"));

    private GameEmojiResults() { }

    public static List<Result> forType(int type) {
        return switch (type) {
            case RPS -> RPS_RESULTS;
            case DICE -> DICE_RESULTS;
            default -> throw new IllegalArgumentException("Unsupported game type");
        };
    }

    public static Result result(int type, int value) {
        List<Result> results = forType(type);
        if (value < 1 || value > results.size()) throw new IllegalArgumentException("Unsupported game result");
        return results.get(value - 1);
    }
}
