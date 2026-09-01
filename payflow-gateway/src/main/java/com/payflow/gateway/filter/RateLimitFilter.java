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
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Duration;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Filter enforcing high-throughput distributed per-IP rate limiting (100 req/s per IP).
 * Backed by Redis distributed atomic counters with a bounded in-memory LRU fallback to prevent memory leaks.
 * When the rate limit is exceeded, responds with HTTP 429 Too Many Requests.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class RateLimitFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(RateLimitFilter.class);
    private static final String REDIS_RATE_LIMIT_PREFIX = "payflow:ratelimit:ip:";
    private static final int MAX_LOCAL_BUCKET_CAPACITY = 5000;

    private final int capacity;
    private final double refillRatePerMs;
    private final ObjectMapper objectMapper;
    private final Optional<StringRedisTemplate> redisTemplateOpt;

    // Bounded LRU cache to prevent heap exhaustion / memory leaks during local fallback
    private final Map<String, TokenBucket> localIpBuckets;

    @Autowired
    public RateLimitFilter(
            @Value("${payflow.ratelimit.requests-per-second:100}") int requestsPerSecond,
            ObjectMapper objectMapper,
            @Autowired(required = false) StringRedisTemplate redisTemplate) {
        this.capacity = requestsPerSecond;
        this.refillRatePerMs = (double) requestsPerSecond / 1000.0;
        this.objectMapper = objectMapper;
        this.redisTemplateOpt = Optional.ofNullable(redisTemplate);

        this.localIpBuckets = Collections.synchronizedMap(new LinkedHashMap<>(128, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<String, TokenBucket> eldest) {
                return size() > MAX_LOCAL_BUCKET_CAPACITY;
            }
        });
    }

    public RateLimitFilter(int requestsPerSecond, ObjectMapper objectMapper) {
        this(requestsPerSecond, objectMapper, null);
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
        boolean allowed = checkRateLimit(clientIp);

        if (allowed) {
            filterChain.doFilter(request, response);
        } else {
            log.warn("Rate limit exceeded for client IP: {} on URI: {}", clientIp, uri);
            response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
            response.setHeader("Retry-After", "1");
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);

            ErrorResponseDto errorDto = new ErrorResponseDto(
                    "RATE_LIMIT_EXCEEDED",
                    "Rate limit of " + capacity + " requests per second exceeded. Please retry shortly."
            );
            response.getWriter().write(objectMapper.writeValueAsString(errorDto));
        }
    }

    private boolean checkRateLimit(String clientIp) {
        if (redisTemplateOpt.isPresent()) {
            try {
                StringRedisTemplate redisTemplate = redisTemplateOpt.get();
                long currentSecond = System.currentTimeMillis() / 1000;
                String redisKey = REDIS_RATE_LIMIT_PREFIX + clientIp + ":" + currentSecond;

                Long count = redisTemplate.opsForValue().increment(redisKey);
                if (count != null) {
                    if (count == 1L) {
                        redisTemplate.expire(redisKey, Duration.ofSeconds(2));
                    }
                    return count <= capacity;
                }
            } catch (Exception e) {
                log.warn("Redis rate limit check failed for IP {}: {}. Falling back to bounded local rate limiter.", clientIp, e.getMessage());
            }
        }

        // Fallback to bounded local TokenBucket
        TokenBucket bucket = localIpBuckets.computeIfAbsent(clientIp, k -> new TokenBucket(capacity, refillRatePerMs));
        return bucket.tryConsume();
    }

    private String extractClientIp(HttpServletRequest request) {
        String xForwardedFor = request.getHeader("X-Forwarded-For");
        if (xForwardedFor != null && !xForwardedFor.isBlank()) {
            return xForwardedFor.split(",")[0].trim();
        }
        String xRealIp = request.getHeader("X-Real-IP");
        if (xRealIp != null && !xRealIp.isBlank()) {
            return xRealIp.trim();
        }
        return request.getRemoteAddr();
    }

    /**
     * High-concurrency thread-safe Token Bucket implementation.
     */
    static class TokenBucket {
        private final int capacity;
        private final double refillRatePerMs;
        private double tokens;
        private long lastRefillTimestamp;

        TokenBucket(int capacity, double refillRatePerMs) {
            this.capacity = capacity;
            this.refillRatePerMs = refillRatePerMs;
            this.tokens = capacity;
            this.lastRefillTimestamp = System.currentTimeMillis();
        }

        synchronized boolean tryConsume() {
            refill();
            if (tokens >= 1.0) {
                tokens -= 1.0;
                return true;
            }
            return false;
        }

        private void refill() {
            long now = System.currentTimeMillis();
            long elapsed = now - lastRefillTimestamp;
            if (elapsed > 0) {
                tokens = Math.min(capacity, tokens + (elapsed * refillRatePerMs));
                lastRefillTimestamp = now;
            }
        }
    }
}

