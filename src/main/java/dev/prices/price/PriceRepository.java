package dev.prices.price;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class PriceRepository {
    private static final String RANGE = """
            FROM prices
            WHERE symbol = :symbol AND fetched_at BETWEEN :from AND :to
            """;

    private static final RowMapper<Price> PRICE_MAPPER = (rs, row) -> new Price(
            rs.getString("symbol"), rs.getBigDecimal("price"), rs.getTimestamp("fetched_at").toInstant());

    private final JdbcClient jdbc;

    public PriceRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void save(Price sample) {
        jdbc.sql("""
                INSERT INTO prices (symbol, price, fetched_at) VALUES (?, ?, ?)
                ON CONFLICT (symbol, fetched_at) DO NOTHING
                """)
                .params(sample.symbol(), sample.price(), Timestamp.from(sample.fetchedAt()))
                .update();
    }

    Optional<Price> latest(String symbol) {
        return jdbc.sql("""
                SELECT symbol, price, fetched_at FROM prices
                WHERE symbol = ? ORDER BY fetched_at DESC LIMIT 1
                """)
                .param(symbol)
                .query(PRICE_MAPPER).optional();
    }

    Optional<BigDecimal> average(String symbol, Period period) {
        return inPeriod("SELECT trim_scale(avg(price)) ", "", symbol, period)
                .query(BigDecimal.class).optional();
    }

    long count(String symbol, Period period) {
        return inPeriod("SELECT count(*) ", "", symbol, period)
                .query(Long.class).single();
    }

    List<Price> page(String symbol, Period period, int limit, long offset) {
        return inPeriod("SELECT symbol, price, fetched_at ",
                "ORDER BY fetched_at DESC LIMIT :limit OFFSET :offset", symbol, period)
                .param("limit", limit).param("offset", offset)
                .query(PRICE_MAPPER).list();
    }

    Optional<BigDecimal> firstPrice(String symbol, Period period) {
        return inPeriod("SELECT price ", "ORDER BY fetched_at ASC LIMIT 1", symbol, period)
                .query(BigDecimal.class).optional();
    }

    Optional<BigDecimal> lastPrice(String symbol, Period period) {
        return inPeriod("SELECT price ", "ORDER BY fetched_at DESC LIMIT 1", symbol, period)
                .query(BigDecimal.class).optional();
    }

    private JdbcClient.StatementSpec inPeriod(String select, String suffix, String symbol, Period period) {
        return jdbc.sql(select + RANGE + suffix)
                .param("symbol", symbol)
                .param("from", Timestamp.from(period.from()))
                .param("to", Timestamp.from(period.to()));
    }
}
