package com.payflow.gateway.filter;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.payflow.common.idempotency.CachedResponse;
import com.payflow.common.idempotency.IdempotencyManager;
import com.payflow.gateway.dto.ErrorResponseDto;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.ContentCachingResponseWrapper;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Filter enforcing robust distributed idempotency with payload fingerprinting and scoped keys.
 *
 * <p><strong>Key Scoping:</strong>
 * Keys are scoped hierarchically as {@code {principal}:{method}:{path}:{clientKey}} to prevent
 * cross-tenant or cross-endpoint collisions.
 *
 * <p><strong>Payload Fingerprinting (Conflict Detection):</strong>
 * Computes a SHA-256 fingerprint of the request body. If a key is reused with a different
 * payload, the request is immediately rejected with HTTP 409 Conflict ({@code IDEMPOTENCY_CONFLICT}).
 *
 * <p><strong>Lifecycle &amp; Guarantees:</strong>
 * <ul>
 *   <li>{@code IN_PROGRESS}: Lock held with owner fencing token. Concurrent duplicates receive 409 Conflict.</li>
 *   <li>{@code COMPLETED}: 2xx responses cached with status, headers, body, and payload hash. Replayed on identical call.</li>
 *   <li>{@code FAILED_CLIENT}: 4xx responses (validation errors) cached to prevent repeated invalid execution.</li>
 *   <li>{@code FAILED_TRANSIENT}: 5xx responses bypass cache, permitting safe retry.</li>
 *   <li>{@code OVERSIZED}: Payloads &gt; 64 KB bypass Redis caching ({@code BYPASS-OVERSIZED}) and rely on database uniqueness.</li>
 *   <li>{@code REDIS_OUTAGE}: Degrades gracefully; durable PostgreSQL unique constraints protect against duplicate money movement.</li>
 * </ul>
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

        // Only enforce idempotency if header is present and method is mutating
        if (idempotencyKey == null || idempotencyKey.isBlank() || !MUTATING_METHODS.contains(request.getMethod().toUpperCase())) {
            filterChain.doFilter(request, response);
            return;
        }

        // Wrap request to permit multiple stream reads (for hashing and downstream processing)
        CachedBodyHttpServletRequest wrappedRequest = new CachedBodyHttpServletRequest(request);
        byte[] requestBody = wrappedRequest.getBody();

        // Check payload size guard
        if (requestBody.length > MAX_CACHEABLE_BODY_BYTES) {
            log.warn("Request body size ({} bytes) exceeds max idempotency cacheable limit ({} bytes). Bypassing Redis cache.",
                    requestBody.length, MAX_CACHEABLE_BODY_BYTES);
            response.setHeader("X-Cache-Lookup", "BYPASS-OVERSIZED");
            filterChain.doFilter(wrappedRequest, response);
            return;
        }

        // If IdempotencyManager is not configured, fall through directly to downstream database uniqueness
        if (idempotencyManagerOpt.isEmpty()) {
            response.setHeader("X-Cache-Lookup", "BYPASS-NO-MANAGER");
            filterChain.doFilter(wrappedRequest, response);
            return;
        }

        IdempotencyManager idempotencyManager = idempotencyManagerOpt.get();
        String trimmedKey = idempotencyKey.trim();
        String payloadHash = computeSha256Hex(requestBody);

        // Scope key by authenticated principal, HTTP method, and path to prevent collisions
        String principal = extractPrincipal();
        String scopedKey = principal + ":" + request.getMethod().toUpperCase() + ":" + request.getRequestURI() + ":" + trimmedKey;

        // 1. Check if cached response already exists
        Optional<CachedResponse> cachedOpt;
        try {
            cachedOpt = idempotencyManager.check(scopedKey);
        } catch (Exception e) {
            log.warn("Redis check failed for idempotency key {}: {}. Falling back to durable DB uniqueness.", scopedKey, e.getMessage());
            response.setHeader("X-Cache-Lookup", "BYPASS-REDIS-OUTAGE");
            filterChain.doFilter(wrappedRequest, response);
            return;
        }

        if (cachedOpt.isPresent()) {
            CachedResponse cached = cachedOpt.get();

            // Detect key reuse with different request payload
            if (cached.payloadHash() != null && !cached.payloadHash().equals(payloadHash)) {
                log.warn("Idempotency conflict for key '{}': payload hash mismatch (cached: {}, incoming: {})",
                        trimmedKey, cached.payloadHash(), payloadHash);
                response.setStatus(HttpStatus.CONFLICT.value());
                response.setHeader("X-Cache-Lookup", "CONFLICT");
                response.setContentType(MediaType.APPLICATION_JSON_VALUE);

                ErrorResponseDto errorDto = new ErrorResponseDto(
                        "IDEMPOTENCY_CONFLICT",
                        "Idempotency key '" + trimmedKey + "' has already been used with a different request payload."
                );
                response.getWriter().write(objectMapper.writeValueAsString(errorDto));
                return;
            }

            // Replay identical response
            log.info("Idempotent replay detected for scoped key: {}", scopedKey);
            response.setStatus(cached.statusCode());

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

        // 2. Acquire distributed execution lock with fencing owner token
        String ownerToken = UUID.randomUUID().toString();
        boolean locked;
        try {
            locked = idempotencyManager.lock(scopedKey, ownerToken, LOCK_TTL);
        } catch (Exception e) {
            log.warn("Redis lock acquisition failed for key {}: {}. Proceeding with durable DB uniqueness.", scopedKey, e.getMessage());
            response.setHeader("X-Cache-Lookup", "BYPASS-REDIS-OUTAGE");
            filterChain.doFilter(wrappedRequest, response);
            return;
        }

        if (!locked) {
            log.warn("Concurrent duplicate request detected for idempotency key: {}", scopedKey);
            response.setStatus(HttpStatus.CONFLICT.value());
            response.setHeader("X-Cache-Lookup", "IN_PROGRESS");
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
            filterChain.doFilter(wrappedRequest, cachingResponse);

            int status = cachingResponse.getStatus();
            // Cache successful (2xx) and client validation errors (4xx) with payload hash
            if ((status >= 200 && status < 300) || (status >= 400 && status < 500)) {
                byte[] bodyBytes = cachingResponse.getContentAsByteArray();
                if (bodyBytes.length <= MAX_CACHEABLE_BODY_BYTES) {
                    Map<String, List<String>> headersToCache = new HashMap<>();
                    for (String headerName : cachingResponse.getHeaderNames()) {
                        if (!HOP_BY_HOP_HEADERS.contains(headerName.toLowerCase())) {
                            headersToCache.put(headerName, new ArrayList<>(cachingResponse.getHeaders(headerName)));
                        }
                    }
                    CachedResponse toCache = new CachedResponse(status, bodyBytes, headersToCache, Instant.now(), payloadHash);
                    try {
                        idempotencyManager.store(scopedKey, toCache);
                        cachingResponse.setHeader("X-Cache-Lookup", status < 300 ? "STORED" : "STORED-CLIENT-ERROR");
                        log.debug("Cached idempotency response for key: {} (status: {})", scopedKey, status);
                    } catch (Exception e) {
                        log.warn("Failed to store idempotency record in Redis for key {}: {}", scopedKey, e.getMessage());
                    }
                }
            } else if (status >= 500) {
                // 5xx errors bypass cache to allow safe retry
                cachingResponse.setHeader("X-Cache-Lookup", "BYPASS-SERVER-ERROR");
            }
        } finally {
            // 4. Safely release lock using owner fencing token
            try {
                idempotencyManager.unlock(scopedKey, ownerToken);
            } catch (Exception e) {
                log.warn("Failed to release Redis idempotency lock for key {}: {}", scopedKey, e.getMessage());
            }
            cachingResponse.copyBodyToResponse();
        }
    }

    private String extractPrincipal() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.isAuthenticated() && auth.getName() != null && !"anonymousUser".equals(auth.getName())) {
            return auth.getName();
        }
        return "anonymous";
    }

    public static String computeSha256Hex(byte[] data) {
        if (data == null || data.length == 0) {
            return "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855"; // Empty hash
        }
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(data);
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 message digest not available", e);
        }
    }

    /**
     * Request wrapper that buffers the request body in memory, permitting multiple stream reads.
     */
    public static class CachedBodyHttpServletRequest extends HttpServletRequestWrapper {
        private final byte[] body;

        public CachedBodyHttpServletRequest(HttpServletRequest request) throws IOException {
            super(request);
            this.body = request.getInputStream().readAllBytes();
        }

        public byte[] getBody() {
            return body;
        }

        @Override
        public ServletInputStream getInputStream() {
            ByteArrayInputStream bais = new ByteArrayInputStream(body);
            return new ServletInputStream() {
                @Override
                public boolean isFinished() {
                    return bais.available() == 0;
                }

                @Override
                public boolean isReady() {
                    return true;
                }

                @Override
                public void setReadListener(ReadListener readListener) {
                }

                @Override
                public int read() {
                    return bais.read();
                }
            };
        }

        @Override
        public BufferedReader getReader() {
            String encoding = getCharacterEncoding();
            Charset charset = encoding != null ? Charset.forName(encoding) : StandardCharsets.UTF_8;
            return new BufferedReader(new InputStreamReader(getInputStream(), charset));
        }
    }
}
