package com.shopcentral.gateway;

import java.nio.charset.StandardCharsets;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.core.io.buffer.DataBufferLimitException;
import org.springframework.core.io.buffer.DataBufferUtils;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpRequestDecorator;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;

import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

@Component
public class BoundedRequestBodyFilter implements GlobalFilter, Ordered {
    private static final byte[] TOO_LARGE_BODY = "{\"error\":\"request_too_large\"}"
            .getBytes(StandardCharsets.UTF_8);

    private final int maxBytes;

    public BoundedRequestBodyFilter(@Value("${shopcentral.gateway.max-request-size}") int maxBytes) {
        if (maxBytes <= 0) {
            throw new IllegalArgumentException("Maximum request size must be positive");
        }
        this.maxBytes = maxBytes;
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        long contentLength = exchange.getRequest().getHeaders().getContentLength();
        if (contentLength > maxBytes) {
            return reject(exchange);
        }

        return DataBufferUtils.join(exchange.getRequest().getBody(), maxBytes)
                .flatMap(body -> {
                    HttpHeaders headers = new HttpHeaders();
                    headers.putAll(exchange.getRequest().getHeaders());
                    headers.setContentLength(body.readableByteCount());
                    ServerHttpRequestDecorator request = new ServerHttpRequestDecorator(exchange.getRequest()) {
                        @Override
                        public HttpHeaders getHeaders() {
                            return headers;
                        }

                        @Override
                        public Flux<DataBuffer> getBody() {
                            return Flux.defer(() -> Mono.just(DataBufferUtils.retain(body)));
                        }
                    };
                    return chain.filter(exchange.mutate().request(request).build())
                            .doFinally(signal -> DataBufferUtils.release(body));
                })
                .switchIfEmpty(chain.filter(exchange))
                .onErrorResume(DataBufferLimitException.class, exception -> reject(exchange));
    }

    private Mono<Void> reject(ServerWebExchange exchange) {
        exchange.getResponse().setStatusCode(HttpStatus.PAYLOAD_TOO_LARGE);
        exchange.getResponse().getHeaders().setContentType(MediaType.APPLICATION_JSON);
        exchange.getResponse().getHeaders().setContentLength(TOO_LARGE_BODY.length);
        return exchange.getResponse().writeWith(Mono.fromSupplier(
                () -> exchange.getResponse().bufferFactory().wrap(TOO_LARGE_BODY)));
    }
}
