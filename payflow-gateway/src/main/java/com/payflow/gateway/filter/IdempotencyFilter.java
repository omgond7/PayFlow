package com.payflow.gateway.filter;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.payflow.common.idempotency.CachedResponse;
import com.payflow.common.idempotency.IdempotencyManager;
import com.payflow.gateway.dto.ErrorResponseDto;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.ContentCachingResponseWrapper;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Filter that enforces Stripe-style HTTP idempotency using Redis-backed distributed locks and caching.
 * Replays identical responses (including headers and body) for completed requests and rejects concurrent duplicate requests with 409 Conflict.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 20)
public class IdempotencyFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(IdempotencyFilter.class);
    public static final String IDEMPOTENCY_HEADER = "Idempotency-Key";
    private static final Duration LOCK_TTL = Duration.ofSeconds(30);
    private static final int MAX_CACHEABLE_BODY_BYTES = 64 * 1024; // 64 KB heap guard

    private static final Set<String> MUTATING_METHODS = Set.of("POST", "PUT", "PATCH");
    private static final Set<String> HOP_BY_HOP_HEADERS = Set.of(
            "connection", "keep-alive", "proxy-authenticate", "proxy-authorization",
            "te", "trailer", "transfer-encoding", "upgrade", "x-cache-lookup"
    );

    private final Optional<IdempotencyManager> idempotencyManagerOpt;
    private final ObjectMapper objectMapper;

    @Autowired
    public IdempotencyFilter(
            @Autowired(required = false) IdempotencyManager idempotencyManager,
            ObjectMapper objectMapper) {
        this.idempotencyManagerOpt = Optional.ofNullable(idempotencyManager);
        this.objectMapper = objectMapper;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {

        String idempotencyKey = request.getHeader(IDEMPOTENCY_HEADER);

        // Only enforce idempotency if header is present, method is mutating, and manager is configured
        if (idempotencyKey == null || idempotencyKey.isBlank() || idempotencyManagerOpt.isEmpty() || !MUTATING_METHODS.contains(request.getMethod().toUpperCase())) {
            filterChain.doFilter(request, response);
            return;
        }

        IdempotencyManager idempotencyManager = idempotencyManagerOpt.get();
        String trimmedKey = idempotencyKey.trim();

        // 1. Check if cached response already exists
        Optional<CachedResponse> cachedOpt = idempotencyManager.check(trimmedKey);
        if (cachedOpt.isPresent()) {
            CachedResponse cached = cachedOpt.get();
            log.info("Idempotent replay detected in Gateway for key: {}", trimmedKey);

            response.setStatus(cached.statusCode());
            
            // Replay original response headers
            if (cached.headers() != null) {
                cached.headers().forEach((name, values) -> {
                    if (values != null) {
                        values.forEach(v -> response.addHeader(name, v));
                    }
                });
            }
            if (response.getContentType() == null) {
                response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            }
            response.setHeader("X-Cache-Lookup", "HIT");

            if (cached.body() != null && cached.body().length > 0) {
                response.getOutputStream().write(cached.body());
            }
            return;
        }

        // 2. Acquire distributed execution lock to prevent concurrent duplicate execution
        String ownerToken = UUID.randomUUID().toString();
        boolean locked = idempotencyManager.lock(trimmedKey, ownerToken, LOCK_TTL);

        if (!locked) {
            log.warn("Concurrent duplicate request detected for idempotency key: {}", trimmedKey);
            response.setStatus(HttpStatus.CONFLICT.value());
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);

            ErrorResponseDto errorDto = new ErrorResponseDto(
                    "CONFLICT",
                    "A request with idempotency key '" + trimmedKey + "' is currently in progress."
            );
            response.getWriter().write(objectMapper.writeValueAsString(errorDto));
            return;
        }

        // 3. Process request while capturing output bytes
        ContentCachingResponseWrapper cachingResponse = new ContentCachingResponseWrapper(response);
        try {
            filterChain.doFilter(request, cachingResponse);

            int status = cachingResponse.getStatus();
            // Cache successful responses (2xx)
            if (status >= 200 && status < 300) {
                byte[] bodyBytes = cachingResponse.getContentAsByteArray();
                if (bodyBytes.length <= MAX_CACHEABLE_BODY_BYTES) {
                    Map<String, List<String>> headersToCache = new HashMap<>();
                    for (String headerName : cachingResponse.getHeaderNames()) {
                        if (!HOP_BY_HOP_HEADERS.contains(headerName.toLowerCase())) {
                            headersToCache.put(headerName, new ArrayList<>(cachingResponse.getHeaders(headerName)));
                        }
                    }
                    CachedResponse toCache = new CachedResponse(status, bodyBytes, headersToCache, Instant.now());
                    idempotencyManager.store(trimmedKey, toCache);
                    log.debug("Successfully cached idempotency response with headers for key: {}", trimmedKey);
                } else {
                    log.warn("Skipping idempotency caching for key {} because payload size ({} bytes) exceeds limit ({} bytes)",
                            trimmedKey, bodyBytes.length, MAX_CACHEABLE_BODY_BYTES);
                }
            }
        } finally {
            // 4. Release lock with fencing token verification
            idempotencyManager.unlock(trimmedKey, ownerToken);
            cachingResponse.copyBodyToResponse();
        }
    }
}
