package dev.prices.api;

import com.fasterxml.jackson.annotation.JsonProperty;
import dev.prices.binance.BinanceProperties;
import dev.prices.price.Period;
import dev.prices.price.Price;
import dev.prices.price.PriceService;
import dev.prices.price.Trend;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/prices")
public class PriceController {
    private final PriceService service;
    private final String symbol;

    public PriceController(PriceService service, BinanceProperties properties) {
        this.service = service;
        this.symbol = properties.symbol();
    }

    @GetMapping("/latest")
    PriceResponse latest() {
        return PriceResponse.from(service.latest().orElseThrow(this::noData));
    }

    @GetMapping("/average")
    AverageResponse average(@RequestParam Instant from, @RequestParam Instant to) {
        return new AverageResponse(service.average(new Period(from, to)).orElseThrow(this::noData));
    }

    @GetMapping
    PageResponse page(@RequestParam Instant from, @RequestParam Instant to,
                      @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        var result = service.page(new Period(from, to), page, size);
        var items = result.items().stream().map(PriceResponse::from).toList();
        return new PageResponse(items, page, size, result.totalElements(), result.hasNext());
    }

    @GetMapping("/trend")
    TrendResponse trend(@RequestParam Instant from, @RequestParam Instant to) {
        Trend trend = service.trend(new Period(from, to)).orElseThrow(this::noData);
        return new TrendResponse(symbol, LocalDate.ofInstant(from, ZoneOffset.UTC),
                LocalDate.ofInstant(to, ZoneOffset.UTC), trend);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    ProblemDetail invalidRequest(IllegalArgumentException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.getMessage());
    }

    private ResponseStatusException noData() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "No matching prices for " + symbol);
    }

    record PriceResponse(String symbol, String price, Instant fetchedAt) {
        static PriceResponse from(Price sample) {
            return new PriceResponse(sample.symbol(), sample.price().toPlainString(), sample.fetchedAt());
        }
    }

    record AverageResponse(BigDecimal averagePrice) {}

    record PageResponse(List<PriceResponse> items, int page, int size, long totalElements, boolean hasNext) {}

    record TrendResponse(String symbol, @JsonProperty("start_date") LocalDate startDate,
                        @JsonProperty("end_date") LocalDate endDate, Trend trend) {}
}
