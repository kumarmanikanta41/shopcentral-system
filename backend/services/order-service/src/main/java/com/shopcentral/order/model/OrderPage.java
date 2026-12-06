package com.shopcentral.order.model;

import java.util.List;

public record OrderPage<T>(List<T> items, int page, int size, long totalElements) {
}
