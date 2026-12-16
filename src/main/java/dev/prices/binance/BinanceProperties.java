package dev.prices.binance;

import java.net.URI;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("binance")
public record BinanceProperties(URI baseUrl, String symbol, Duration pollInterval,
                                Duration connectTimeout, Duration readTimeout, Duration fallbackCooldown) {
    public BinanceProperties {
        if (symbol == null || !symbol.matches("[A-Z0-9]+")) {
            throw new IllegalArgumentException("BINANCE_SYMBOL must contain uppercase letters or digits");
        }
        if (pollInterval.compareTo(Duration.ofSeconds(1)) < 0) {
            throw new IllegalArgumentException("BINANCE_POLL_INTERVAL must be at least PT1S");
        }
        if (connectTimeout.isNegative() || connectTimeout.isZero()
                || readTimeout.isNegative() || readTimeout.isZero()
                || fallbackCooldown.isNegative() || fallbackCooldown.isZero()) {
            throw new IllegalArgumentException("Timeouts and fallback cooldown must be positive");
        }
    }
}
