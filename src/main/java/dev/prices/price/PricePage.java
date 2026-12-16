package dev.prices.price;

import java.util.List;

public record PricePage(List<Price> items, int page, int size, long totalElements, boolean hasNext) {}
