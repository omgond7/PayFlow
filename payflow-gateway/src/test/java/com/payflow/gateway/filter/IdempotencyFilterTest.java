package com.payflow.gateway.filter;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.payflow.common.idempotency.CachedResponse;
import com.payflow.common.idempotency.IdempotencyManager;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class IdempotencyFilterTest {

    private IdempotencyManager idempotencyManager;
    private ObjectMapper objectMapper;
    private IdempotencyFilter idempotencyFilter;
    private FilterChain filterChain;

    @BeforeEach
    void setUp() {
        idempotencyManager = mock(IdempotencyManager.class);
        objectMapper = JsonMapper.builder().findAndAddModules().build();
        idempotencyFilter = new IdempotencyFilter(idempotencyManager, objectMapper);
        filterChain = mock(FilterChain.class);
    }

    @Test
    @DisplayName("Request without Idempotency-Key header passes through without checking cache")
    void testRequestWithoutHeader_PassesThrough() throws ServletException, IOException {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/payments");
        MockHttpServletResponse response = new MockHttpServletResponse();

        idempotencyFilter.doFilterInternal(request, response, filterChain);

        verify(filterChain).doFilter(any(), any());
        verify(idempotencyManager, never()).check(anyString());
    }

    @Test
    @DisplayName("Cached response replay returns stored status, body, and X-Cache-Lookup header")
    void testCachedResponse_ReplaysStoredResult() throws ServletException, IOException {
        String key = "test-idem-key-100";
        byte[] requestBody = "{\"amount\":1000,\"currency\":\"INR\"}".getBytes(StandardCharsets.UTF_8);
        String payloadHash = IdempotencyFilter.computeSha256Hex(requestBody);

        byte[] cachedResponseBody = "{\"paymentId\":\"abc-123\",\"status\":\"CREATED\"}".getBytes(StandardCharsets.UTF_8);
        CachedResponse cachedResponse = new CachedResponse(201, cachedResponseBody, Map.of(), Instant.now(), payloadHash);

        String scopedKey = "anonymous:POST:/api/v1/payments:" + key;
        when(idempotencyManager.check(scopedKey)).thenReturn(Optional.of(cachedResponse));

        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/payments");
        request.addHeader("Idempotency-Key", key);
        request.setContent(requestBody);
        MockHttpServletResponse response = new MockHttpServletResponse();

        idempotencyFilter.doFilterInternal(request, response, filterChain);

        assertEquals(201, response.getStatus());
        assertEquals("HIT", response.getHeader("X-Cache-Lookup"));
        assertEquals("{\"paymentId\":\"abc-123\",\"status\":\"CREATED\"}", response.getContentAsString());

        verify(filterChain, never()).doFilter(any(), any());
    }

    @Test
    @DisplayName("Same key with different request payload returns 409 Conflict with IDEMPOTENCY_CONFLICT")
    void testSameKey_DifferentPayload_Returns409Conflict() throws ServletException, IOException {
        String key = "test-idem-conflict-key";
        byte[] originalBody = "{\"amount\":1000,\"currency\":\"INR\"}".getBytes(StandardCharsets.UTF_8);
        String originalHash = IdempotencyFilter.computeSha256Hex(originalBody);

        byte[] cachedResponseBody = "{\"paymentId\":\"abc-123\",\"status\":\"CREATED\"}".getBytes(StandardCharsets.UTF_8);
        CachedResponse cachedResponse = new CachedResponse(201, cachedResponseBody, Map.of(), Instant.now(), originalHash);

        String scopedKey = "anonymous:POST:/api/v1/payments:" + key;
        when(idempotencyManager.check(scopedKey)).thenReturn(Optional.of(cachedResponse));

        // Replay with DIFFERENT payload (amount = 5000)
        byte[] differentBody = "{\"amount\":5000,\"currency\":\"INR\"}".getBytes(StandardCharsets.UTF_8);
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/payments");
        request.addHeader("Idempotency-Key", key);
        request.setContent(differentBody);
        MockHttpServletResponse response = new MockHttpServletResponse();

        idempotencyFilter.doFilterInternal(request, response, filterChain);

        assertEquals(409, response.getStatus());
        assertEquals("CONFLICT", response.getHeader("X-Cache-Lookup"));
        assertTrue(response.getContentAsString().contains("IDEMPOTENCY_CONFLICT"));
        verify(filterChain, never()).doFilter(any(), any());
    }

    @Test
    @DisplayName("Concurrent in-flight duplicate request returns 409 Conflict")
    void testConcurrentRequest_Returns409() throws ServletException, IOException {
        String key = "test-idem-key-200";
        String scopedKey = "anonymous:POST:/api/v1/payments:" + key;

        when(idempotencyManager.check(scopedKey)).thenReturn(Optional.empty());
        when(idempotencyManager.lock(eq(scopedKey), anyString(), any(Duration.class))).thenReturn(false);

        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/payments");
        request.addHeader("Idempotency-Key", key);
        MockHttpServletResponse response = new MockHttpServletResponse();

        idempotencyFilter.doFilterInternal(request, response, filterChain);

        assertEquals(409, response.getStatus());
        assertEquals("IN_PROGRESS", response.getHeader("X-Cache-Lookup"));
        assertTrue(response.getContentAsString().contains("CONFLICT"));
        verify(filterChain, never()).doFilter(any(), any());
    }

    @Test
    @DisplayName("New request executes filter chain, stores 2xx response, and releases lock")
    void testNewRequest_ExecutesAndStoresResponse() throws ServletException, IOException {
        String key = "test-idem-key-300";
        String scopedKey = "anonymous:POST:/api/v1/payments:" + key;

        when(idempotencyManager.check(scopedKey)).thenReturn(Optional.empty());
        when(idempotencyManager.lock(eq(scopedKey), anyString(), any(Duration.class))).thenReturn(true);

        doAnswer(invocation -> {
            jakarta.servlet.http.HttpServletResponse resp = invocation.getArgument(1);
            resp.setStatus(201);
            resp.getWriter().write("{\"paymentId\":\"xyz-789\",\"status\":\"CREATED\"}");
            return null;
        }).when(filterChain).doFilter(any(), any());

        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/payments");
        request.addHeader("Idempotency-Key", key);
        MockHttpServletResponse response = new MockHttpServletResponse();

        idempotencyFilter.doFilterInternal(request, response, filterChain);

        assertEquals(201, response.getStatus());
        verify(idempotencyManager).store(eq(scopedKey), any(CachedResponse.class));
        verify(idempotencyManager).unlock(eq(scopedKey), anyString());
    }

    @Test
    @DisplayName("Client 4xx validation error is cached to prevent repeated downstream execution")
    void testClientError_IsCached() throws ServletException, IOException {
        String key = "test-client-err-key";
        String scopedKey = "anonymous:POST:/api/v1/payments:" + key;

        when(idempotencyManager.check(scopedKey)).thenReturn(Optional.empty());
        when(idempotencyManager.lock(eq(scopedKey), anyString(), any(Duration.class))).thenReturn(true);

        doAnswer(invocation -> {
            jakarta.servlet.http.HttpServletResponse resp = invocation.getArgument(1);
            resp.setStatus(400);
            resp.getWriter().write("{\"code\":\"VALIDATION_ERROR\",\"message\":\"amount must be positive\"}");
            return null;
        }).when(filterChain).doFilter(any(), any());

        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/payments");
        request.addHeader("Idempotency-Key", key);
        MockHttpServletResponse response = new MockHttpServletResponse();

        idempotencyFilter.doFilterInternal(request, response, filterChain);

        assertEquals(400, response.getStatus());
        assertEquals("STORED-CLIENT-ERROR", response.getHeader("X-Cache-Lookup"));
        verify(idempotencyManager).store(eq(scopedKey), any(CachedResponse.class));
        verify(idempotencyManager).unlock(eq(scopedKey), anyString());
    }

    @Test
    @DisplayName("Server 5xx transient error is NOT cached, allowing client safe retry")
    void testServerError_IsNotCached() throws ServletException, IOException {
        String key = "test-server-err-key";
        String scopedKey = "anonymous:POST:/api/v1/payments:" + key;

        when(idempotencyManager.check(scopedKey)).thenReturn(Optional.empty());
        when(idempotencyManager.lock(eq(scopedKey), anyString(), any(Duration.class))).thenReturn(true);

        doAnswer(invocation -> {
            jakarta.servlet.http.HttpServletResponse resp = invocation.getArgument(1);
            resp.setStatus(503);
            resp.getWriter().write("{\"code\":\"SERVICE_UNAVAILABLE\"}");
            return null;
        }).when(filterChain).doFilter(any(), any());

        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/payments");
        request.addHeader("Idempotency-Key", key);
        MockHttpServletResponse response = new MockHttpServletResponse();

        idempotencyFilter.doFilterInternal(request, response, filterChain);

        assertEquals(503, response.getStatus());
        assertEquals("BYPASS-SERVER-ERROR", response.getHeader("X-Cache-Lookup"));
        verify(idempotencyManager, never()).store(eq(scopedKey), any());
        verify(idempotencyManager).unlock(eq(scopedKey), anyString());
    }

    @Test
    @DisplayName("Oversized payload (>64KB) bypasses Redis cache and proceeds to durable database uniqueness")
    void testOversizedPayload_BypassesRedisCache() throws ServletException, IOException {
        String key = "test-oversized-key";
        byte[] largePayload = new byte[70 * 1024]; // 70 KB > 64 KB limit

        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/payments");
        request.addHeader("Idempotency-Key", key);
        request.setContent(largePayload);
        MockHttpServletResponse response = new MockHttpServletResponse();

        idempotencyFilter.doFilterInternal(request, response, filterChain);

        assertEquals("BYPASS-OVERSIZED", response.getHeader("X-Cache-Lookup"));
        verify(filterChain).doFilter(any(), eq(response));
        verify(idempotencyManager, never()).check(anyString());
    }

    @Test
    @DisplayName("Redis outage / failure bypasses Redis and relies on durable database uniqueness")
    void testRedisOutage_BypassesRedisSafely() throws ServletException, IOException {
        String key = "test-redis-down-key";
        String scopedKey = "anonymous:POST:/api/v1/payments:" + key;

        when(idempotencyManager.check(scopedKey)).thenThrow(new RuntimeException("Redis connection timed out"));

        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/payments");
        request.addHeader("Idempotency-Key", key);
        MockHttpServletResponse response = new MockHttpServletResponse();

        idempotencyFilter.doFilterInternal(request, response, filterChain);

        assertEquals("BYPASS-REDIS-OUTAGE", response.getHeader("X-Cache-Lookup"));
        verify(filterChain).doFilter(any(), eq(response));
    }

    @Test
    @DisplayName("GET request with Idempotency-Key header bypasses idempotency filter")
    void testGetRequest_BypassesFilter() throws ServletException, IOException {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/payments/123");
        request.addHeader("Idempotency-Key", "key-get");
        MockHttpServletResponse response = new MockHttpServletResponse();

        idempotencyFilter.doFilterInternal(request, response, filterChain);

        verify(filterChain).doFilter(any(), eq(response));
        verify(idempotencyManager, never()).check(anyString());
    }
}
