package dev.prices.price;

import java.time.Instant;

public record Period(Instant from, Instant to) {
    public Period {
        if (from.isAfter(to)) {
            throw new IllegalArgumentException("from must not be later than to");
        }
    }
}
