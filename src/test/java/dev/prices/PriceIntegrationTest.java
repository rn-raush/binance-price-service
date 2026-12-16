package dev.prices;

import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.serverError;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.github.tomakehurst.wiremock.client.WireMock;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import dev.prices.binance.PricePoller;
import dev.prices.price.Price;
import dev.prices.price.PriceRepository;
import java.math.BigDecimal;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@ActiveProfiles("test")
@AutoConfigureMockMvc
@Transactional
class PriceIntegrationTest {
    private static final String API = "/api/v1/prices";
    private static final String RANGE = "?from=2026-09-01T00:00:00Z&to=2026-09-30T23:59:59Z";
    private static final String BINANCE = "/api/v3/avgPrice?symbol=BNBUSDT";
    private static final Instant START = Instant.parse("2026-09-01T00:00:00Z");
    private static final Instant END = Instant.parse("2026-09-30T23:59:59Z");

    @RegisterExtension
    static WireMockExtension exchange = WireMockExtension.newInstance()
            .options(wireMockConfig().dynamicPort()).build();

    @DynamicPropertySource
    static void configureExchange(DynamicPropertyRegistry registry) {
        registry.add("binance.base-url", exchange::baseUrl);
    }

    @Autowired MockMvc mvc;
    @Autowired PricePoller poller;
    @Autowired PriceRepository repository;

    @Test
    void savesValidResponseAfterServerErrorAndIgnoresInvalidPayload() throws Exception {
        exchange.stubFor(WireMock.get(urlEqualTo(BINANCE)).willReturn(serverError()));
        poller.poll();
        mvc.perform(get(API + "/latest")).andExpect(status().isNotFound());

        exchange.stubFor(WireMock.get(urlEqualTo(BINANCE)).willReturn(okJson("""
                {"mins":5,"price":"123.45678901","closeTime":1694061154503}
                """)));
        poller.poll();
        exchange.stubFor(WireMock.get(urlEqualTo(BINANCE)).willReturn(okJson("{\"price\":\"invalid\"}")));
        poller.poll();

        mvc.perform(get(API + "/latest"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.symbol").value("BNBUSDT"))
                .andExpect(jsonPath("$.price").value("123.45678901"))
                .andExpect(jsonPath("$.fetchedAt").value(org.hamcrest.Matchers.matchesPattern(
                        "\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}Z")));
        exchange.verify(3, getRequestedFor(urlEqualTo(BINANCE)));
    }

    @Test
    void includesBothBoundsAndIgnoresDuplicatesAndOtherSymbols() throws Exception {
        var first = new Price("BNBUSDT", new BigDecimal("10.10"), START);
        repository.save(first);
        repository.save(first);
        repository.save(new Price("BNBUSDT", new BigDecimal("10.30"), END));
        repository.save(new Price("BNBUSDT", BigDecimal.ONE, START.minusSeconds(1)));
        repository.save(new Price("BNBUSDT", BigDecimal.TEN, END.plusSeconds(1)));
        repository.save(new Price("BTCUSDT", BigDecimal.ONE, END.plusSeconds(2)));

        mvc.perform(get(API + "/latest"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fetchedAt").value("2026-10-01T00:00:00Z"));
        mvc.perform(get(API + "/average" + RANGE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.averagePrice").isNumber())
                .andExpect(jsonPath("$.averagePrice").value(org.hamcrest.Matchers.comparesEqualTo(new BigDecimal("10.2")), BigDecimal.class));
        mvc.perform(get(API + "/trend" + RANGE))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {"symbol":"BNBUSDT","start_date":"2026-09-01","end_date":"2026-09-30","trend":"UPWARD"}
                        """));
        mvc.perform(get(API + RANGE + "&size=1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].price").value("10.30"))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(1))
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.hasNext").value(true));
        mvc.perform(get(API + RANGE + "&page=1&size=1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].price").value("10.10"))
                .andExpect(jsonPath("$.hasNext").value(false));
    }

    @Test
    void singleSampleIsFlat() throws Exception {
        repository.save(new Price("BNBUSDT", BigDecimal.TEN, START));
        mvc.perform(get(API + "/trend?from=" + START + "&to=" + START))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.trend").value("FLAT"));
    }

    @Test
    void emptyPeriodHasNoAggregatesAndAnEmptyPage() throws Exception {
        mvc.perform(get(API + "/average" + RANGE)).andExpect(status().isNotFound());
        mvc.perform(get(API + "/trend" + RANGE)).andExpect(status().isNotFound());
        mvc.perform(get(API + RANGE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty())
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.totalElements").value(0))
                .andExpect(jsonPath("$.hasNext").value(false));
    }

    @ParameterizedTest
    @ValueSource(strings = {RANGE + "&page=-1", RANGE + "&size=0", RANGE + "&size=101",
            "/average?from=2026-09-02T00:00:00Z&to=2026-09-01T00:00:00Z",
            "/trend?from=invalid&to=2026-09-01T00:00:00Z", "/average"})
    void rejectsInvalidInput(String path) throws Exception {
        mvc.perform(get(API + path))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }
}
