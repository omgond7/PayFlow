package com.payflow.gateway.filter;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.payflow.gateway.dto.ErrorResponseDto;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.web.util.matcher.IpAddressMatcher;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.LongSupplier;

/**
 * Filter enforcing high-throughput distributed per-IP rate limiting using a Token Bucket algorithm.
 *
 * <p><strong>IP Derivation &amp; Reverse Proxy Security:</strong>
 * Forwarding headers ({@code X-Forwarded-For}, {@code X-Real-IP}) are untrusted by default.
 * If {@code payflow.ratelimit.trusted-proxies} is empty or the direct socket connection
 * ({@code request.getRemoteAddr()}) is not in the trusted proxy set, all forwarding headers are ignored,
 * preventing IP spoofing. If the direct remote address is a trusted proxy, {@code X-Forwarded-For}
 * is traversed right-to-left to determine the first untrusted upstream client IP.
 *
 * <p><strong>Rate Limiting Algorithm:</strong>
 * A real Token Bucket algorithm is enforced in Redis via an atomic Lua script that stores
 * {@code {tokens, last_refill}}. Tokens continuously refill at {@code capacity} tokens per second.
 *
 * <p><strong>Redis Outage &amp; Fallback Tradeoffs:</strong>
 * During a Redis outage, the filter falls back to an in-memory bounded LRU Token Bucket.
 * In a multi-instance deployment, each gateway instance maintains its own local bucket during
 * outages, meaning the aggregate cluster-wide limit scales up to {@code N * capacity}.
 * The response header {@code X-RateLimit-Fallback: local} is explicitly added to indicate degradation.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class RateLimitFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(RateLimitFilter.class);
    private static final String REDIS_RATE_LIMIT_PREFIX = "payflow:ratelimit:tb:";
    private static final int MAX_LOCAL_BUCKET_CAPACITY = 5000;

    @SuppressWarnings("rawtypes")
    private static final RedisScript<List> TOKEN_BUCKET_SCRIPT = new DefaultRedisScript<>(
            """
            local key = KEYS[1]
            local capacity = tonumber(ARGV[1])
            local refill_rate = tonumber(ARGV[2])
            local now = tonumber(ARGV[3])
            local requested = tonumber(ARGV[4])
            local ttl = tonumber(ARGV[5])

            local data = redis.call('HMGET', key, 'tokens', 'last_refill')
            local tokens = tonumber(data[1])
            local last_refill = tonumber(data[2])

            if not tokens then
                tokens = capacity
                last_refill = now
            else
                local elapsed = math.max(0, (now - last_refill) / 1000.0)
                tokens = math.min(capacity, tokens + (elapsed * refill_rate))
                last_refill = now
            end

            if tokens >= requested then
                tokens = tokens - requested
                redis.call('HMSET', key, 'tokens', tokens, 'last_refill', last_refill)
                redis.call('EXPIRE', key, ttl)
                return {1, math.floor(tokens), 0}
            else
                redis.call('HMSET', key, 'tokens', tokens, 'last_refill', last_refill)
                redis.call('EXPIRE', key, ttl)
                local needed = requested - tokens
                local retry_after_ms = math.ceil((needed / refill_rate) * 1000)
                return {0, math.floor(tokens), retry_after_ms}
            end
            """,
            List.class
    );

    private final int capacity;
    private final double refillRatePerMs;
    private final ObjectMapper objectMapper;
    private final Optional<StringRedisTemplate> redisTemplateOpt;
    private final List<IpAddressMatcher> trustedProxyMatchers;
    private final LongSupplier clock;

    // Bounded LRU cache to prevent heap exhaustion / memory leaks during local fallback
    private final Map<String, TokenBucket> localIpBuckets;

    @Autowired
    public RateLimitFilter(
            @Value("${payflow.ratelimit.requests-per-second:100}") int requestsPerSecond,
            @Value("${payflow.ratelimit.trusted-proxies:}") String trustedProxiesConfig,
            ObjectMapper objectMapper,
            @Autowired(required = false) StringRedisTemplate redisTemplate) {
        this(requestsPerSecond, trustedProxiesConfig, objectMapper, redisTemplate, System::currentTimeMillis);
    }

    /**
     * Constructor with an injectable millisecond clock, so tests can advance time explicitly instead of
     * racing the wall clock (a refill during a slow test run otherwise turns a 429 into a 200).
     */
    RateLimitFilter(
            int requestsPerSecond,
            String trustedProxiesConfig,
            ObjectMapper objectMapper,
            StringRedisTemplate redisTemplate,
            LongSupplier clock) {
        this.clock = clock;
        this.capacity = requestsPerSecond;
        this.refillRatePerMs = (double) requestsPerSecond / 1000.0;
        this.objectMapper = objectMapper;
        this.redisTemplateOpt = Optional.ofNullable(redisTemplate);

        this.trustedProxyMatchers = parseTrustedProxies(trustedProxiesConfig);

        this.localIpBuckets = Collections.synchronizedMap(new LinkedHashMap<>(128, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<String, TokenBucket> eldest) {
                return size() > MAX_LOCAL_BUCKET_CAPACITY;
            }
        });
    }

    public RateLimitFilter(int requestsPerSecond, ObjectMapper objectMapper) {
        this(requestsPerSecond, "", objectMapper, null);
    }

    public RateLimitFilter(int requestsPerSecond, ObjectMapper objectMapper, StringRedisTemplate redisTemplate) {
        this(requestsPerSecond, "", objectMapper, redisTemplate);
    }


    private static List<IpAddressMatcher> parseTrustedProxies(String trustedProxiesConfig) {
        if (trustedProxiesConfig == null || trustedProxiesConfig.isBlank()) {
            return Collections.emptyList();
        }
        List<IpAddressMatcher> matchers = new ArrayList<>();
        for (String proxy : trustedProxiesConfig.split(",")) {
            String trimmed = proxy.trim();
            if (!trimmed.isEmpty()) {
                try {
                    matchers.add(new IpAddressMatcher(trimmed));
                } catch (Exception e) {
                    log.error("Invalid trusted proxy configuration entry '{}': {}", trimmed, e.getMessage());
                }
            }
        }
        return Collections.unmodifiableList(matchers);
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {

        // Skip rate limiting for actuator and static health probes
        String uri = request.getRequestURI();
        if (uri.startsWith("/actuator")) {
            filterChain.doFilter(request, response);
            return;
        }

        String clientIp = extractClientIp(request);
        RateLimitResult result = checkRateLimit(clientIp);

        // Standard rate limiting headers
        response.setHeader("X-RateLimit-Limit", String.valueOf(capacity));
        response.setHeader("X-RateLimit-Remaining", String.valueOf(result.remaining()));
        if (result.isFallback()) {
            response.setHeader("X-RateLimit-Fallback", "local");
        }

        if (result.allowed()) {
            filterChain.doFilter(request, response);
        } else {
            log.warn("Rate limit exceeded for client IP: {} on URI: {}", clientIp, uri);
            response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
            long retrySeconds = Math.max(1, (long) Math.ceil(result.retryAfterMs() / 1000.0));
            response.setHeader("Retry-After", String.valueOf(retrySeconds));
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);

            ErrorResponseDto errorDto = new ErrorResponseDto(
                    "RATE_LIMIT_EXCEEDED",
                    "Rate limit of " + capacity + " requests per second exceeded. Please retry shortly."
            );
            response.getWriter().write(objectMapper.writeValueAsString(errorDto));
        }
    }

    private RateLimitResult checkRateLimit(String clientIp) {
        if (redisTemplateOpt.isPresent()) {
            try {
                StringRedisTemplate redisTemplate = redisTemplateOpt.get();
                String redisKey = REDIS_RATE_LIMIT_PREFIX + clientIp;
                long now = clock.getAsLong();

                List<?> res = redisTemplate.execute(
                        TOKEN_BUCKET_SCRIPT,
                        Collections.singletonList(redisKey),
                        String.valueOf(capacity),
                        String.valueOf(capacity),
                        String.valueOf(now),
                        "1",
                        "60"
                );

                if (res != null && res.size() >= 3) {
                    long allowed = ((Number) res.get(0)).longValue();
                    long remaining = ((Number) res.get(1)).longValue();
                    long retryAfterMs = ((Number) res.get(2)).longValue();
                    return allowed == 1
                            ? RateLimitResult.allowed(remaining, false)
                            : RateLimitResult.denied(remaining, retryAfterMs, false);
                }
            } catch (Exception e) {
                log.warn("Redis rate limit check failed for IP {}: {}. Falling back to bounded local rate limiter.", clientIp, e.getMessage());
            }
        }

        // Fallback to bounded local TokenBucket
        TokenBucket bucket = localIpBuckets.computeIfAbsent(clientIp, k -> new TokenBucket(capacity, refillRatePerMs, clock));
        return bucket.tryConsume();
    }

    /**
     * Securely extracts client IP.
     * Forwarding headers are only trusted if the connection's direct remote address matches a trusted proxy.
     */
    public String extractClientIp(HttpServletRequest request) {
        String directRemoteAddr = request.getRemoteAddr();

        if (trustedProxyMatchers.isEmpty() || !isTrusted(directRemoteAddr)) {
            // Direct caller is untrusted or no reverse proxies are configured: ignore forwarding headers
            return directRemoteAddr != null ? directRemoteAddr : "127.0.0.1";
        }

        // Direct caller IS a trusted proxy: parse X-Forwarded-For right-to-left
        String xForwardedFor = request.getHeader("X-Forwarded-For");
        if (xForwardedFor != null && !xForwardedFor.isBlank()) {
            String[] hops = xForwardedFor.split(",");
            for (int i = hops.length - 1; i >= 0; i--) {
                String hop = hops[i].trim();
                if (!isTrusted(hop)) {
                    return hop;
                }
            }
            return hops[0].trim();
        }

        String xRealIp = request.getHeader("X-Real-IP");
        if (xRealIp != null && !xRealIp.isBlank()) {
            return xRealIp.trim();
        }

        return directRemoteAddr;
    }

    private boolean isTrusted(String ip) {
        if (ip == null || ip.isBlank() || trustedProxyMatchers.isEmpty()) {
            return false;
        }
        for (IpAddressMatcher matcher : trustedProxyMatchers) {
            try {
                if (matcher.matches(ip)) {
                    return true;
                }
            } catch (Exception ignored) {
            }
        }
        return false;
    }

    public record RateLimitResult(boolean allowed, long remaining, long retryAfterMs, boolean isFallback) {
        public static RateLimitResult allowed(long remaining, boolean isFallback) {
            return new RateLimitResult(true, remaining, 0, isFallback);
        }

        public static RateLimitResult denied(long remaining, long retryAfterMs, boolean isFallback) {
            return new RateLimitResult(false, remaining, retryAfterMs, isFallback);
        }
    }

    /**
     * High-concurrency thread-safe in-memory Token Bucket implementation.
     */
    public static class TokenBucket {
        private final int capacity;
        private final double refillRatePerMs;
        private double tokens;
        private long lastRefillTimestamp;

        private final LongSupplier clock;

        public TokenBucket(int capacity, double refillRatePerMs) {
            this(capacity, refillRatePerMs, System::currentTimeMillis);
        }

        TokenBucket(int capacity, double refillRatePerMs, LongSupplier clock) {
            this.capacity = capacity;
            this.refillRatePerMs = refillRatePerMs;
            this.clock = clock;
            this.tokens = capacity;
            this.lastRefillTimestamp = clock.getAsLong();
        }

        public synchronized RateLimitResult tryConsume() {
            refill();
            if (tokens >= 1.0) {
                tokens -= 1.0;
                return RateLimitResult.allowed((long) Math.floor(tokens), true);
            }
            long neededMs = Math.max(1, (long) Math.ceil((1.0 - tokens) / refillRatePerMs));
            return RateLimitResult.denied((long) Math.floor(tokens), neededMs, true);
        }

        private void refill() {
            long now = clock.getAsLong();
            long elapsed = now - lastRefillTimestamp;
            if (elapsed > 0) {
                tokens = Math.min(capacity, tokens + (elapsed * refillRatePerMs));
                lastRefillTimestamp = now;
            }
        }
    }
}
