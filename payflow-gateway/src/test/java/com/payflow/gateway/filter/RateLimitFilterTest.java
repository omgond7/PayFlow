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

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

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

        verify(filterChain, times(100)).doFilter(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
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
    @DisplayName("Actuator endpoints bypass rate limiting")
    void testActuator_BypassesRateLimit() throws ServletException, IOException {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/actuator/health");
        MockHttpServletResponse response = new MockHttpServletResponse();

        rateLimitFilter.doFilterInternal(request, response, filterChain);

        assertEquals(200, response.getStatus());
        verify(filterChain).doFilter(request, response);
    }
}
