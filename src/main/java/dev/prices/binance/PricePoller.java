package dev.prices.binance;

import dev.prices.price.Price;
import dev.prices.price.PriceRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpHeaders;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

@Component
public class PricePoller {
    private static final Logger log = LoggerFactory.getLogger(PricePoller.class);

    private final BinanceClient client;
    private final BinanceProperties properties;
    private final PriceRepository repository;
    private final Clock clock;

    // Only the fixed-delay task accesses this state. Retry the same sample after a DB error.
    private Price pending;
    private Instant resumeAt = Instant.MIN;

    PricePoller(BinanceClient client, BinanceProperties properties, PriceRepository repository, Clock clock) {
        this.client = client;
        this.properties = properties;
        this.repository = repository;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${binance.poll-interval}")
    public void poll() {
        if (clock.instant().isBefore(resumeAt)) {
            return;
        }
        try {
            if (pending == null) {
                var price = client.fetchPrice(properties.symbol());
                pending = new Price(properties.symbol(), price, clock.instant().truncatedTo(ChronoUnit.SECONDS));
            }
            repository.save(pending);
            pending = null;
        } catch (RestClientResponseException e) {
            int status = e.getStatusCode().value();
            if (status == 429 || status == 418) {
                resumeAt = clock.instant().plus(retryDelay(e.getResponseHeaders()));
                log.warn("Binance HTTP {}, polling paused until {}", status, resumeAt);
            } else {
                log.warn("Binance HTTP {} for {}: {}", status, properties.symbol(), e.getResponseBodyAsString());
            }
        } catch (RestClientException e) {
            log.warn("Could not fetch {}: {}", properties.symbol(), e.getMessage());
        } catch (DataAccessException e) {
            log.error("Will retry saving {} at the next tick", pending, e);
        }
    }

    private Duration retryDelay(HttpHeaders headers) {
        String value = headers == null ? null : headers.getFirst(HttpHeaders.RETRY_AFTER);
        if (value != null) {
            try {
                int seconds = Integer.parseInt(value.trim());
                if (seconds > 0) {
                    return Duration.ofSeconds(seconds);
                }
            } catch (NumberFormatException ignored) {
                // Binance specifies seconds. Never retry immediately on a malformed header.
            }
        }
        return properties.fallbackCooldown();
    }
}
