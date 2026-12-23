package com.nice.mm.core.feature;

/** Stable recipe IDs are shared by backup, the panel and the PCM worker. */
public record VoiceHiFi(int preset, int noise, int clarity, int bass, int air, int dynamics, boolean limiter) {
    public static final int CUSTOM = 5;
    public VoiceHiFi {
        if (preset < 0 || preset > CUSTOM || !percent(noise) || !percent(clarity) ||
                !percent(bass) || !percent(air) || !percent(dynamics))
            throw new IllegalArgumentException("Invalid voice recipe");
    }
    private static boolean percent(int n) { return n >= 0 && n <= 100; }

    public static VoiceHiFi preset(int id) {
        return switch (id) {
            case 0 -> new VoiceHiFi(0, 32, 35, 12, 22, 40, true); // natural
            case 1 -> new VoiceHiFi(1, 55, 74,  5, 25, 62, true); // speech
            case 2 -> new VoiceHiFi(2,  6, 20, 24, 28, 14, true); // music
            case 3 -> new VoiceHiFi(3, 25, 18, 58,  6, 36, true); // warm
            case 4 -> new VoiceHiFi(4, 90, 44,  0,  4, 26, true); // noise reduction
            default -> throw new IllegalArgumentException("Unknown voice recipe");
        };
    }
    public String encode() {
        return preset == CUSTOM ? "5," + noise + "," + clarity + "," + bass + "," + air + "," + dynamics + "," + (limiter ? 1 : 0)
                                : Integer.toString(preset);
    }
    public static VoiceHiFi parse(String value) {
        if (value == null || value.isEmpty() || value.length() > 23) return null;
        if (value.length() == 1 && value.charAt(0) >= '0' && value.charAt(0) <= '4')
            return preset(value.charAt(0) - '0');
        String[] args = value.split(",", -1);
        if (args.length != 7 || !args[0].equals("5")) return null;
        try {
            var recipe = new VoiceHiFi(CUSTOM, Integer.parseInt(args[1]), Integer.parseInt(args[2]),
                    Integer.parseInt(args[3]), Integer.parseInt(args[4]), Integer.parseInt(args[5]), args[6].equals("1"));
            return recipe.encode().equals(value) ? recipe : null;
        } catch (IllegalArgumentException invalid) { return null; }
    }
}
