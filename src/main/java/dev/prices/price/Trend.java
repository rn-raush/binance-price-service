package dev.prices.price;

import java.math.BigDecimal;

public enum Trend {
    UPWARD, DOWNWARD, FLAT;

    public static Trend between(BigDecimal first, BigDecimal last) {
        int comparison = last.compareTo(first);
        if (comparison == 0) {
            return FLAT;
        }
        return comparison > 0 ? UPWARD : DOWNWARD;
    }
}
