package dev.prices.price;

import dev.prices.binance.BinanceProperties;
import java.math.BigDecimal;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PriceService {
    private static final int MAX_PAGE_SIZE = 100;

    private final PriceRepository repository;
    private final String symbol;

    public PriceService(PriceRepository repository, BinanceProperties properties) {
        this.repository = repository;
        this.symbol = properties.symbol();
    }

    public Optional<Price> latest() {
        return repository.latest(symbol);
    }

    public Optional<BigDecimal> average(Period period) {
        return repository.average(symbol, period);
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PricePage page(Period period, int page, int size) {
        if (page < 0 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new IllegalArgumentException("page must be >= 0 and size between 1 and " + MAX_PAGE_SIZE);
        }
        long offset = (long) page * size;
        long total = repository.count(symbol, period);
        var items = repository.page(symbol, period, size, offset);
        return new PricePage(items, page, size, total, offset + items.size() < total);
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Optional<Trend> trend(Period period) {
        return repository.firstPrice(symbol, period)
                .flatMap(first -> repository.lastPrice(symbol, period).map(last -> Trend.between(first, last)));
    }
}
