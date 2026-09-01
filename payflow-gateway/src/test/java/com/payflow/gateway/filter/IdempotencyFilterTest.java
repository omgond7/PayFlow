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

        verify(filterChain).doFilter(request, response);
        verify(idempotencyManager, never()).check(anyString());
    }

    @Test
    @DisplayName("Cached response replay returns stored status, body and X-Cache-Lookup header")
    void testCachedResponse_ReplaysStoredResult() throws ServletException, IOException {
        String key = "test-idem-key-100";
        byte[] cachedBody = "{\"paymentId\":\"abc-123\",\"status\":\"CREATED\"}".getBytes(StandardCharsets.UTF_8);
        CachedResponse cachedResponse = new CachedResponse(201, cachedBody, Instant.now());

        when(idempotencyManager.check(key)).thenReturn(Optional.of(cachedResponse));

        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/payments");
        request.addHeader("Idempotency-Key", key);
        MockHttpServletResponse response = new MockHttpServletResponse();

        idempotencyFilter.doFilterInternal(request, response, filterChain);

        assertEquals(201, response.getStatus());
        assertEquals("HIT", response.getHeader("X-Cache-Lookup"));
        assertEquals("{\"paymentId\":\"abc-123\",\"status\":\"CREATED\"}", response.getContentAsString());

        verify(filterChain, never()).doFilter(any(), any());
    }

    @Test
    @DisplayName("Concurrent in-flight duplicate request returns 409 Conflict")
    void testConcurrentRequest_Returns409() throws ServletException, IOException {
        String key = "test-idem-key-200";

        when(idempotencyManager.check(key)).thenReturn(Optional.empty());
        when(idempotencyManager.lock(eq(key), anyString(), any(Duration.class))).thenReturn(false);

        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/payments");
        request.addHeader("Idempotency-Key", key);
        MockHttpServletResponse response = new MockHttpServletResponse();

        idempotencyFilter.doFilterInternal(request, response, filterChain);

        assertEquals(409, response.getStatus());
        assertTrue(response.getContentAsString().contains("CONFLICT"));
        verify(filterChain, never()).doFilter(any(), any());
    }

    @Test
    @DisplayName("New request executes filter chain, stores 2xx response, and releases lock")
    void testNewRequest_ExecutesAndStoresResponse() throws ServletException, IOException {
        String key = "test-idem-key-300";

        when(idempotencyManager.check(key)).thenReturn(Optional.empty());
        when(idempotencyManager.lock(eq(key), anyString(), any(Duration.class))).thenReturn(true);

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
        verify(idempotencyManager).store(eq(key), any(CachedResponse.class));
        verify(idempotencyManager).unlock(eq(key), anyString());
    }

    @Test
    @DisplayName("Cached response replay preserves custom headers and Content-Type")
    void testCachedResponse_ReplaysHeaders() throws ServletException, IOException {
        String key = "test-idem-key-headers";
        byte[] cachedBody = "{\"paymentId\":\"abc-456\"}".getBytes(StandardCharsets.UTF_8);
        java.util.Map<String, java.util.List<String>> headers = java.util.Map.of(
                "Content-Type", java.util.List.of("application/json"),
                "X-Custom-Trace", java.util.List.of("trace-999")
        );
        CachedResponse cachedResponse = new CachedResponse(200, cachedBody, headers, Instant.now());

        when(idempotencyManager.check(key)).thenReturn(Optional.of(cachedResponse));

        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/payments");
        request.addHeader("Idempotency-Key", key);
        MockHttpServletResponse response = new MockHttpServletResponse();

        idempotencyFilter.doFilterInternal(request, response, filterChain);

        assertEquals(200, response.getStatus());
        assertEquals("HIT", response.getHeader("X-Cache-Lookup"));
        assertEquals("trace-999", response.getHeader("X-Custom-Trace"));
        assertEquals("application/json", response.getHeader("Content-Type"));
        assertEquals("{\"paymentId\":\"abc-456\"}", response.getContentAsString());
    }

    @Test
    @DisplayName("GET request with Idempotency-Key header bypasses idempotency filter")
    void testGetRequest_BypassesFilter() throws ServletException, IOException {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/payments/123");
        request.addHeader("Idempotency-Key", "key-get");
        MockHttpServletResponse response = new MockHttpServletResponse();

        idempotencyFilter.doFilterInternal(request, response, filterChain);

        verify(filterChain).doFilter(request, response);
        verify(idempotencyManager, never()).check(anyString());
    }
}
