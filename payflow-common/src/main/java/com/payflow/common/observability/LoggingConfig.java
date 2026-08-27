package com.payflow.common.observability;

import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.MDC;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;

import java.io.IOException;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;

/**
 * Observability configuration for MDC-based trace correlation and structured logging enrichment.
 */
@Configuration
public class LoggingConfig {

    public static final String TRACE_ID_KEY = "trace_id";
    public static final String CORRELATION_ID_KEY = "correlation_id";
    public static final String TRACE_HEADER = "X-Trace-Id";
    public static final String CORRELATION_HEADER = "X-Correlation-Id";

    @Bean
    @Order(Ordered.HIGHEST_PRECEDENCE)
    @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
    public Filter mdcFilter() {
        return new Filter() {
            @Override
            public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
                    throws IOException, ServletException {
                if (request instanceof HttpServletRequest httpRequest) {
                    String traceId = httpRequest.getHeader(TRACE_HEADER);
                    if (traceId == null || traceId.isBlank()) {
                        traceId = httpRequest.getHeader(CORRELATION_HEADER);
                    }
                    if (traceId == null || traceId.isBlank()) {
                        traceId = UUID.randomUUID().toString();
                    }

                    MDC.put(TRACE_ID_KEY, traceId);
                    MDC.put(CORRELATION_ID_KEY, traceId);

                    if (response instanceof HttpServletResponse httpResponse) {
                        httpResponse.setHeader(TRACE_HEADER, traceId);
                    }
                }

                try {
                    chain.doFilter(request, response);
                } finally {
                    MDC.remove(TRACE_ID_KEY);
                    MDC.remove(CORRELATION_ID_KEY);
                }
            }
        };
    }

    /**
     * Executes a runnable action with temporary MDC context enrichment.
     */
    public static void withContext(String key, String value, Runnable action) {
        String previous = MDC.get(key);
        try {
            MDC.put(key, value);
            action.run();
        } finally {
            if (previous != null) {
                MDC.put(key, previous);
            } else {
                MDC.remove(key);
            }
        }
    }

    /**
     * Executes a callable action with temporary MDC context enrichment and returns a value.
     */
    public static <T> T withContext(String key, String value, Callable<T> action) throws Exception {
        String previous = MDC.get(key);
        try {
            MDC.put(key, value);
            return action.call();
        } finally {
            if (previous != null) {
                MDC.put(key, previous);
            } else {
                MDC.remove(key);
            }
        }
    }

    /**
     * Executes an action with multiple MDC properties.
     */
    public static void withContext(Map<String, String> context, Runnable action) {
        if (context == null || context.isEmpty()) {
            action.run();
            return;
        }

        try {
            context.forEach(MDC::put);
            action.run();
        } finally {
            context.keySet().forEach(MDC::remove);
        }
    }
}
