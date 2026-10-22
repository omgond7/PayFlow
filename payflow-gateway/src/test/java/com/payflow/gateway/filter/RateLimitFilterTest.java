package com.payflow.gateway.filter;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class RateLimitFilterTest {

    private RateLimitFilter rateLimitFilter;
    private ObjectMapper objectMapper;
    private FilterChain filterChain;

    /**
     * Manual clock shared by the filter under test. Time only moves when a test advances it, so the
     * assertions do not depend on how fast the machine happens to run (a slow CI runner otherwise lets
     * a token refill in the middle of a burst).
     */
    private AtomicLong nowMs;

    @BeforeEach
    void setUp() {
        objectMapper = JsonMapper.builder().findAndAddModules().build();
        nowMs = new AtomicLong(1_000_000L);
        rateLimitFilter = new RateLimitFilter(100, "", objectMapper, null, nowMs::get);
        filterChain = mock(FilterChain.class);
    }

    @Test
    @DisplayName("Up to 100 requests from same IP pass through successfully with rate limit headers")
    void testRateLimit_UnderThreshold_Passes() throws ServletException, IOException {
        String clientIp = "192.168.1.100";

        for (int i = 0; i < 100; i++) {
            MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/payments");
            request.setRemoteAddr(clientIp);
            MockHttpServletResponse response = new MockHttpServletResponse();

            rateLimitFilter.doFilterInternal(request, response, filterChain);

            assertEquals(200, response.getStatus(), "Request " + (i + 1) + " should succeed");
            assertEquals("100", response.getHeader("X-RateLimit-Limit"));
            assertNotNull(response.getHeader("X-RateLimit-Remaining"));
            assertEquals("local", response.getHeader("X-RateLimit-Fallback"));
        }

        verify(filterChain, times(100)).doFilter(any(), any());
    }

    @Test
    @DisplayName("101st request from same IP within burst returns 429 Too Many Requests")
    void testRateLimit_Exceeded_Returns429() throws ServletException, IOException {
        String clientIp = "192.168.1.200";

        // Consume all 100 tokens
        for (int i = 0; i < 100; i++) {
            MockHttpServletRequest req = new MockHttpServletRequest("POST", "/api/v1/payments");
            req.setRemoteAddr(clientIp);
            rateLimitFilter.doFilterInternal(req, new MockHttpServletResponse(), filterChain);
        }

        // 101st request
        MockHttpServletRequest request101 = new MockHttpServletRequest("POST", "/api/v1/payments");
        request101.setRemoteAddr(clientIp);
        MockHttpServletResponse response101 = new MockHttpServletResponse();

        rateLimitFilter.doFilterInternal(request101, response101, filterChain);

        assertEquals(429, response101.getStatus());
        assertEquals("100", response101.getHeader("X-RateLimit-Limit"));
        assertEquals("0", response101.getHeader("X-RateLimit-Remaining"));
        assertEquals("local", response101.getHeader("X-RateLimit-Fallback"));
        assertNotNull(response101.getHeader("Retry-After"));
        assertTrue(response101.getContentAsString().contains("RATE_LIMIT_EXCEEDED"));

        // 100 requests/s refills one token every 10 ms, so the same client is served again after that
        nowMs.addAndGet(10);
        MockHttpServletRequest retry = new MockHttpServletRequest("POST", "/api/v1/payments");
        retry.setRemoteAddr(clientIp);
        MockHttpServletResponse retryResponse = new MockHttpServletResponse();

        rateLimitFilter.doFilterInternal(retry, retryResponse, filterChain);

        assertEquals(200, retryResponse.getStatus(), "A token must have refilled after 10 ms");
    }

    @Test
    @DisplayName("Spoofed forwarding headers are ignored when no trusted proxies are configured")
    void testSpoofedHeaders_IgnoredWithoutTrustedProxies() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("198.51.100.5");
        request.addHeader("X-Forwarded-For", "8.8.8.8, 1.1.1.1");
        request.addHeader("X-Real-IP", "9.9.9.9");

        // RateLimitFilter without trusted proxy config
        String extractedIp = rateLimitFilter.extractClientIp(request);

        assertEquals("198.51.100.5", extractedIp, "Must ignore X-Forwarded-For and X-Real-IP when no trusted proxy configured");
    }

    @Test
    @DisplayName("Spoofed forwarding headers are ignored when direct remote connection is untrusted")
    void testSpoofedHeaders_IgnoredWhenRemoteConnectionUntrusted() {
        // Trusted proxies: 10.0.0.0/8
        RateLimitFilter filterWithProxies = new RateLimitFilter(100, "10.0.0.0/8, 127.0.0.1", objectMapper, null);

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("203.0.113.195"); // Public untrusted IP
        request.addHeader("X-Forwarded-For", "10.0.0.1, 192.168.1.1");
        request.addHeader("X-Real-IP", "10.0.0.1");

        String extractedIp = filterWithProxies.extractClientIp(request);

        assertEquals("203.0.113.195", extractedIp, "Must use direct connection address when remote connection is untrusted");
    }

    @Test
    @DisplayName("Trusted proxy right-to-left traversal extracts the first untrusted upstream IP")
    void testTrustedProxy_RightToLeftTraversal() {
        // Trusted proxies: 10.0.0.0/8 and 172.16.0.0/12
        RateLimitFilter filterWithProxies = new RateLimitFilter(100, "10.0.0.0/8, 172.16.0.0/12", objectMapper, null);

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("10.0.1.50"); // Direct connection is trusted proxy
        // Hops: client (198.51.100.77) -> intermediate proxy (172.16.1.1) -> direct proxy (10.0.1.50)
        // With client attempting to spoof leftmost "1.1.1.1": "1.1.1.1, 198.51.100.77, 172.16.1.1"
        request.addHeader("X-Forwarded-For", "1.1.1.1, 198.51.100.77, 172.16.1.1");

        String extractedIp = filterWithProxies.extractClientIp(request);

        assertEquals("198.51.100.77", extractedIp, "Must skip trusted intermediate proxy (172.16.1.1) and extract 198.51.100.77");
    }

    @Test
    @DisplayName("Token bucket refills tokens over time")
    void testTokenBucket_RefillsOverTime() {
        // Capacity = 5, Refill = 50 tokens/sec (1 token every 20ms)
        RateLimitFilter.TokenBucket bucket = new RateLimitFilter.TokenBucket(5, 0.05, nowMs::get);

        // Consume all 5 tokens
        for (int i = 0; i < 5; i++) {
            assertTrue(bucket.tryConsume().allowed(), "Token " + (i + 1) + " should be consumed");
        }

        // 6th attempt should be rejected
        RateLimitFilter.RateLimitResult deniedResult = bucket.tryConsume();
        org.junit.jupiter.api.Assertions.assertFalse(deniedResult.allowed());
        assertTrue(deniedResult.retryAfterMs() > 0);

        // 19 ms is not enough for a whole token at 1 token per 20 ms: still denied
        nowMs.addAndGet(19);
        org.junit.jupiter.api.Assertions.assertFalse(bucket.tryConsume().allowed(), "Less than one token has refilled");

        // Two more ms completes the 20 ms window, so exactly one token is available
        nowMs.addAndGet(2);
        RateLimitFilter.RateLimitResult refilledResult = bucket.tryConsume();
        assertTrue(refilledResult.allowed(), "Token should be available after refill window");
    }

    @Test
    @DisplayName("Redis Token Bucket Lua script enforces rate limiting")
    @SuppressWarnings("unchecked")
    void testRedisRateLimiting_TokenBucketScript() throws ServletException, IOException {
        StringRedisTemplate redisTemplate = mock(StringRedisTemplate.class);

        // 1. Allowed response: [allowed=1, remaining=99, retry_after_ms=0]
        when(redisTemplate.execute(any(RedisScript.class), anyList(), any(), any(), any(), any(), any()))
                .thenReturn(List.of(1L, 99L, 0L));

        RateLimitFilter redisFilter = new RateLimitFilter(100, objectMapper, redisTemplate);

        MockHttpServletRequest request1 = new MockHttpServletRequest("POST", "/api/v1/payments");
        request1.setRemoteAddr("10.0.0.1");
        MockHttpServletResponse response1 = new MockHttpServletResponse();

        redisFilter.doFilterInternal(request1, response1, filterChain);

        assertEquals(200, response1.getStatus());
        assertEquals("100", response1.getHeader("X-RateLimit-Limit"));
        assertEquals("99", response1.getHeader("X-RateLimit-Remaining"));
        org.junit.jupiter.api.Assertions.assertNull(response1.getHeader("X-RateLimit-Fallback"));

        // 2. Denied response: [allowed=0, remaining=0, retry_after_ms=1000]
        when(redisTemplate.execute(any(RedisScript.class), anyList(), any(), any(), any(), any(), any()))
                .thenReturn(List.of(0L, 0L, 1000L));

        MockHttpServletRequest request2 = new MockHttpServletRequest("POST", "/api/v1/payments");
        request2.setRemoteAddr("10.0.0.1");
        MockHttpServletResponse response2 = new MockHttpServletResponse();

        redisFilter.doFilterInternal(request2, response2, filterChain);

        assertEquals(429, response2.getStatus());
        assertEquals("100", response2.getHeader("X-RateLimit-Limit"));
        assertEquals("0", response2.getHeader("X-RateLimit-Remaining"));
        assertEquals("1", response2.getHeader("Retry-After"));
    }

    @Test
    @DisplayName("Redis outage / exception falls back to local in-memory token bucket with degradation header")
    @SuppressWarnings("unchecked")
    void testRedisOutage_FallsBackToLocal() throws ServletException, IOException {
        StringRedisTemplate redisTemplate = mock(StringRedisTemplate.class);
        when(redisTemplate.execute(any(RedisScript.class), anyList(), any(), any(), any(), any(), any()))
                .thenThrow(new RuntimeException("Redis connection refused"));

        RateLimitFilter redisFilter = new RateLimitFilter(100, objectMapper, redisTemplate);

        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/payments");
        request.setRemoteAddr("192.168.1.10");
        MockHttpServletResponse response = new MockHttpServletResponse();

        redisFilter.doFilterInternal(request, response, filterChain);

        // Local fallback should allow the request and include the fallback header
        assertEquals(200, response.getStatus());
        assertEquals("100", response.getHeader("X-RateLimit-Limit"));
        assertEquals("local", response.getHeader("X-RateLimit-Fallback"));
        verify(filterChain).doFilter(any(), any());
    }

    @Test
    @DisplayName("Actuator endpoints bypass rate limiting")
    void testActuator_BypassesRateLimit() throws ServletException, IOException {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/actuator/health");
        MockHttpServletResponse response = new MockHttpServletResponse();

        rateLimitFilter.doFilterInternal(request, response, filterChain);

        assertEquals(200, response.getStatus());
        verify(filterChain).doFilter(request, response);
    }
}
