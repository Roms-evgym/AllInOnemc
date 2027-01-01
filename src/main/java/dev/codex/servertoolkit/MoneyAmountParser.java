package dev.codex.servertoolkit;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Parses compact player-entered currency amounts such as 1k, 2.5m, 1B and 1t. */
public final class MoneyAmountParser {
    private static final Pattern AMOUNT = Pattern.compile("^([0-9]+(?:[.,][0-9]+)?)([kKmMbBtT]?)$");
    private MoneyAmountParser() {}

    /**
     * k = 1,000; m = 1,000,000; B = 1,000,000,000,000 (German Billion);
     * t = 1,000,000,000,000,000,000 (German Trillion).
     * Returns null for invalid or non-finite-sized input.
     */
    public static BigDecimal parse(String raw) {
        if (raw == null) return null;
        String text = raw.trim().replace(" ", "");
        Matcher matcher = AMOUNT.matcher(text);
        if (!matcher.matches()) return null;
        try {
            BigDecimal value = new BigDecimal(matcher.group(1).replace(',', '.'));
            String suffix = matcher.group(2).toLowerCase(Locale.ROOT);
            BigDecimal multiplier = switch (suffix) {
                case "k" -> BigDecimal.valueOf(1_000L);
                case "m" -> BigDecimal.valueOf(1_000_000L);
                case "b" -> new BigDecimal("1000000000000");
                case "t" -> new BigDecimal("1000000000000000000");
                default -> BigDecimal.ONE;
            };
            return value.multiply(multiplier).setScale(2, RoundingMode.HALF_UP);
        } catch (NumberFormatException | ArithmeticException exception) {
            return null;
        }
    }

    public static String normalize(String raw) {
        BigDecimal value = parse(raw);
        return value == null ? null : value.stripTrailingZeros().toPlainString();
    }
}
