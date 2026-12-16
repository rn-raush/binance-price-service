package dev.prices.binance;

import static org.mockito.Mockito.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import dev.prices.price.Price;
import dev.prices.price.PriceRepository;
import java.math.BigDecimal;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.dao.TransientDataAccessResourceException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.ResourceAccessException;

class PricePollerTest {
    private static final Instant NOW = Instant.parse("2026-09-01T10:00:00Z");
    private static final BigDecimal PRICE = new BigDecimal("10.12345678");

    private final BinanceClient client = mock(BinanceClient.class);
    private final PriceRepository repository = mock(PriceRepository.class);
    private final Clock clock = mock(Clock.class);
    private final BinanceProperties properties = new BinanceProperties(
            URI.create("https://example.org"), "BNBUSDT", Duration.ofSeconds(30),
            Duration.ofSeconds(3), Duration.ofSeconds(10), Duration.ofMinutes(1));
    private final PricePoller poller = new PricePoller(client, properties, repository, clock);

    @BeforeEach
    void setTime() {
        when(clock.instant()).thenReturn(NOW);
    }

    @ParameterizedTest
    @CsvSource({"429, 120, 120", "418, 600, 600", "429, broken, 60", "418, , 60", "429, -1, 60"})
    void respectsCooldown(int status, String retryAfter, int delay) {
        var headers = new HttpHeaders();
        if (retryAfter != null) {
            headers.set(HttpHeaders.RETRY_AFTER, retryAfter);
        }
        var error = HttpClientErrorException.create(HttpStatus.valueOf(status), "Blocked", headers, null, null);
        when(client.fetchPrice("BNBUSDT")).thenThrow(error).thenReturn(PRICE);

        poller.poll();
        when(clock.instant()).thenReturn(NOW.plusSeconds(delay - 1));
        poller.poll();
        verify(client).fetchPrice("BNBUSDT");
        verifyNoInteractions(repository);

        when(clock.instant()).thenReturn(NOW.plusSeconds(delay));
        poller.poll();
        verify(repository).save(new Price("BNBUSDT", PRICE, NOW.plusSeconds(delay)));
    }

    @Test
    void recoversFromTimeoutAndUsesReceiptTime() {
        when(client.fetchPrice("BNBUSDT")).thenThrow(new ResourceAccessException("timeout"))
                .thenAnswer(invocation -> {
                    when(clock.instant()).thenReturn(NOW.plusMillis(32001));
                    return PRICE;
                });

        poller.poll();
        verifyNoInteractions(repository);
        poller.poll();
        verify(repository).save(new Price("BNBUSDT", PRICE, NOW.plusSeconds(32)));
    }

    @Test
    void retriesPendingSampleBeforeMakingAnotherRequest() {
        when(client.fetchPrice("BNBUSDT")).thenReturn(PRICE);
        doThrow(new TransientDataAccessResourceException("connection lost")).doNothing()
                .when(repository).save(any());

        poller.poll();
        when(clock.instant()).thenReturn(NOW.plusSeconds(30));
        poller.poll();

        verify(client).fetchPrice("BNBUSDT");
        verify(repository, times(2)).save(new Price("BNBUSDT", PRICE, NOW));

        when(clock.instant()).thenReturn(NOW.plusSeconds(60));
        poller.poll();
        verify(repository).save(new Price("BNBUSDT", PRICE, NOW.plusSeconds(60)));
    }
}
