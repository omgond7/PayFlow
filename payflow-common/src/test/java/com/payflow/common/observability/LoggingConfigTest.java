package com.payflow.common.observability;

import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.slf4j.MDC;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class LoggingConfigTest {

    private LoggingConfig loggingConfig;

    @BeforeEach
    void setUp() {
        loggingConfig = new LoggingConfig();
        MDC.clear();
    }

    @AfterEach
    void tearDown() {
        MDC.clear();
    }

    @Test
    void testMdcFilterWithHeader() throws ServletException, IOException {
        Filter filter = loggingConfig.mdcFilter();
        HttpServletRequest request = mock(HttpServletRequest.class);
        HttpServletResponse response = mock(HttpServletResponse.class);
        FilterChain chain = mock(FilterChain.class);

        when(request.getHeader(LoggingConfig.TRACE_HEADER)).thenReturn("custom-trace-id-123");

        AtomicReference<String> capturedTraceId = new AtomicReference<>();
        doAnswer(invocation -> {
            capturedTraceId.set(MDC.get(LoggingConfig.TRACE_ID_KEY));
            return null;
        }).when(chain).doFilter(request, response);

        filter.doFilter(request, response, chain);

        assertThat(capturedTraceId.get()).isEqualTo("custom-trace-id-123");
        verify(response).setHeader(eq(LoggingConfig.TRACE_HEADER), eq("custom-trace-id-123"));
        // Ensure MDC is cleaned up after request execution
        assertThat(MDC.get(LoggingConfig.TRACE_ID_KEY)).isNull();
    }

    @Test
    void testMdcFilterGeneratesTraceIdWhenMissing() throws ServletException, IOException {
        Filter filter = loggingConfig.mdcFilter();
        HttpServletRequest request = mock(HttpServletRequest.class);
        HttpServletResponse response = mock(HttpServletResponse.class);
        FilterChain chain = mock(FilterChain.class);

        when(request.getHeader(LoggingConfig.TRACE_HEADER)).thenReturn(null);
        when(request.getHeader(LoggingConfig.CORRELATION_HEADER)).thenReturn(null);

        AtomicReference<String> capturedTraceId = new AtomicReference<>();
        doAnswer(invocation -> {
            capturedTraceId.set(MDC.get(LoggingConfig.TRACE_ID_KEY));
            return null;
        }).when(chain).doFilter(request, response);

        filter.doFilter(request, response, chain);

        assertThat(capturedTraceId.get()).isNotBlank();
        verify(response).setHeader(eq(LoggingConfig.TRACE_HEADER), eq(capturedTraceId.get()));
        assertThat(MDC.get(LoggingConfig.TRACE_ID_KEY)).isNull();
    }

    @Test
    void testWithContextRunnable() {
        AtomicReference<String> capturedVal = new AtomicReference<>();
        LoggingConfig.withContext("user_id", "usr_999", () -> {
            capturedVal.set(MDC.get("user_id"));
        });

        assertThat(capturedVal.get()).isEqualTo("usr_999");
        assertThat(MDC.get("user_id")).isNull();
    }

    @Test
    void testWithContextCallable() throws Exception {
        String result = LoggingConfig.withContext("account_id", "acc_111", () -> {
            assertThat(MDC.get("account_id")).isEqualTo("acc_111");
            return "SUCCESS";
        });

        assertThat(result).isEqualTo("SUCCESS");
        assertThat(MDC.get("account_id")).isNull();
    }

    @Test
    void testWithContextMap() {
        Map<String, String> context = Map.of("key1", "val1", "key2", "val2");
        LoggingConfig.withContext(context, () -> {
            assertThat(MDC.get("key1")).isEqualTo("val1");
            assertThat(MDC.get("key2")).isEqualTo("val2");
        });

        assertThat(MDC.get("key1")).isNull();
        assertThat(MDC.get("key2")).isNull();
    }
}
