package dev.prices.binance;

import java.math.BigDecimal;
import java.net.http.HttpClient;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Component
class BinanceClient {
    private final RestClient client;

    BinanceClient(RestClient.Builder builder, BinanceProperties properties) {
        var http = HttpClient.newBuilder().connectTimeout(properties.connectTimeout()).build();
        var factory = new JdkClientHttpRequestFactory(http);
        factory.setReadTimeout(properties.readTimeout());
        client = builder.baseUrl(properties.baseUrl().toString()).requestFactory(factory).build();
    }

    BigDecimal fetchPrice(String symbol) {
        Quote quote = client.get()
                .uri("/api/v3/avgPrice?symbol={symbol}", symbol)
                .retrieve()
                .body(Quote.class);
        if (quote == null || quote.price() == null || quote.price().signum() <= 0) {
            throw new RestClientException("Missing or non-positive price for " + symbol);
        }
        return quote.price();
    }

    private record Quote(BigDecimal price) {}
}
