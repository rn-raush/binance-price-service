package dev.prices.price;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class TrendTest {
    @ParameterizedTest
    @CsvSource({
            "10.00000001, 10.00000002, UPWARD",
            "1000000000.00000001, 1000000000.00000000, DOWNWARD",
            "10.0, 10.000, FLAT"
    })
    void comparesValuesWithoutLosingPrecision(BigDecimal first, BigDecimal last, Trend expected) {
        assertThat(Trend.between(first, last)).isEqualTo(expected);
    }
}
