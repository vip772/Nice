package com.nice.mm.core.feature;

import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.SettingKey;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.regex.Pattern;

/** Independent account switches and the original pl amount normalization/calculation rules. */
public final class CustomBalanceSettings {
    public static final String ID = "custom_balance";
    public static final String ROUTE = "custom-balance";
    public static final String MODE_FIXED = "fixed";
    public static final String MODE_INCREASE = "increase";
    public static final String MODE_DECREASE = "decrease";
    public static final String DEFAULT_AMOUNT = "0.00";
    public static final int MAX_AMOUNT_LENGTH = 128;
    private static final Pattern AMOUNT = Pattern.compile("[+-]?\\d+(?:\\.\\d+)?");

    public static final SettingKey<Boolean> BALANCE_ENABLED = flag("balance_enabled");
    public static final SettingKey<Boolean> LQT_ENABLED = flag("lqt_enabled");
    public static final SettingKey<Boolean> BUSINESS_ENABLED = flag("business_enabled");
    public static final SettingKey<String> BALANCE_AMOUNT = amount("balance_amount");
    public static final SettingKey<String> LQT_AMOUNT = amount("lqt_amount");
    public static final SettingKey<String> BUSINESS_AMOUNT = amount("business_amount");
    public static final SettingKey<String> BALANCE_MODE = mode("balance_mode");
    public static final SettingKey<String> LQT_MODE = mode("lqt_mode");
    public static final SettingKey<String> BUSINESS_MODE = mode("business_mode");
    public static final List<SettingKey<Boolean>> ACTIVATION_SWITCHES = List.of(
            BALANCE_ENABLED, LQT_ENABLED, BUSINESS_ENABLED);
    public static final List<SettingKey<?>> ALL_SETTINGS = List.of(
            BALANCE_ENABLED, LQT_ENABLED, BUSINESS_ENABLED, BALANCE_AMOUNT, LQT_AMOUNT,
            BUSINESS_AMOUNT, BALANCE_MODE, LQT_MODE, BUSINESS_MODE);

    private CustomBalanceSettings() { }

    private static SettingKey<Boolean> flag(String name) {
        return new SettingKey<>(ID + "." + name, ID, Boolean.class, false, 1, BackupPolicy.INCLUDE, value -> true);
    }
    private static SettingKey<String> amount(String name) {
        return new SettingKey<>(ID + "." + name, ID, String.class, DEFAULT_AMOUNT, 1, BackupPolicy.INCLUDE,
                value -> value.length() <= MAX_AMOUNT_LENGTH && value.matches("[0-9.,]*"));
    }
    private static SettingKey<String> mode(String name) {
        return new SettingKey<>(ID + "." + name, ID, String.class, MODE_FIXED, 1, BackupPolicy.INCLUDE,
                value -> value.equals(MODE_FIXED) || value.equals(MODE_INCREASE) || value.equals(MODE_DECREASE));
    }
    public static String normalizeAmount(String value) {
        return amountDecimal(value).abs().setScale(2, RoundingMode.HALF_UP).toPlainString();
    }
    public static BigDecimal amountDecimal(String value) {
        var matcher = AMOUNT.matcher(value == null ? "" : value.replace(",", ""));
        if (!matcher.find()) return BigDecimal.ZERO.setScale(2);
        try { return new BigDecimal(matcher.group()).setScale(2, RoundingMode.HALF_UP); }
        catch (NumberFormatException invalid) { return BigDecimal.ZERO.setScale(2); }
    }
    public static String resolveAmount(String configured, String actual, String mode) {
        BigDecimal configuredAmount = amountDecimal(configured).abs();
        BigDecimal actualAmount = amountDecimal(actual);
        BigDecimal resolved = MODE_INCREASE.equals(mode) ? actualAmount.add(configuredAmount)
                : MODE_DECREASE.equals(mode) ? actualAmount.subtract(configuredAmount) : configuredAmount;
        return resolved.max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP).toPlainString();
    }
}