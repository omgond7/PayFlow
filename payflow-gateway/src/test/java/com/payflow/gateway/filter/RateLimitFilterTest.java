package com.payflow.gateway.filter;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class RateLimitFilterTest {

    private RateLimitFilter rateLimitFilter;
    private ObjectMapper objectMapper;
    private FilterChain filterChain;

    @BeforeEach
    void setUp() {
        objectMapper = JsonMapper.builder().findAndAddModules().build();
        rateLimitFilter = new RateLimitFilter(100, objectMapper);
        filterChain = mock(FilterChain.class);
    }

    @Test
    @DisplayName("Up to 100 requests from same IP pass through successfully")
    void testRateLimit_UnderThreshold_Passes() throws ServletException, IOException {
        String clientIp = "192.168.1.100";

        for (int i = 0; i < 100; i++) {
            MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/payments");
            request.setRemoteAddr(clientIp);
            MockHttpServletResponse response = new MockHttpServletResponse();

            rateLimitFilter.doFilterInternal(request, response, filterChain);

            assertEquals(200, response.getStatus(), "Request " + (i + 1) + " should succeed");
        }

        verify(filterChain, times(100)).doFilter(any(), any());
    }

    @Test
    @DisplayName("101st request from same IP within same window returns 429 Too Many Requests")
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
        assertEquals("1", response101.getHeader("Retry-After"));
        org.junit.jupiter.api.Assertions.assertTrue(response101.getContentAsString().contains("RATE_LIMIT_EXCEEDED"));
    }

    @Test
    @DisplayName("Redis distributed rate limiting enforces limit")
    void testRedisRateLimiting_EnforcesLimit() throws ServletException, IOException {
        StringRedisTemplate redisTemplate = mock(StringRedisTemplate.class);
        @SuppressWarnings("unchecked")
        ValueOperations<String, String> ops = mock(ValueOperations.class);
        when(redisTemplate.opsForValue()).thenReturn(ops);

        // First request count = 1
        when(ops.increment(anyString())).thenReturn(1L);

        RateLimitFilter redisFilter = new RateLimitFilter(100, objectMapper, redisTemplate);

        MockHttpServletRequest request1 = new MockHttpServletRequest("POST", "/api/v1/payments");
        request1.setRemoteAddr("10.0.0.1");
        MockHttpServletResponse response1 = new MockHttpServletResponse();
        redisFilter.doFilterInternal(request1, response1, filterChain);
        assertEquals(200, response1.getStatus());

        // 101st request count = 101
        when(ops.increment(anyString())).thenReturn(101L);
        MockHttpServletRequest request101 = new MockHttpServletRequest("POST", "/api/v1/payments");
        request101.setRemoteAddr("10.0.0.1");
        MockHttpServletResponse response101 = new MockHttpServletResponse();
        redisFilter.doFilterInternal(request101, response101, filterChain);
        assertEquals(429, response101.getStatus());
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
