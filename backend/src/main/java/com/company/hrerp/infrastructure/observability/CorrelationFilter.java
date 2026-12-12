package com.company.hrerp.infrastructure.observability;

import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.util.UUID;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class CorrelationFilter extends OncePerRequestFilter {
    @Override protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
            FilterChain chain) throws ServletException, IOException {
        // Generate server-side: arbitrary request headers must never enter logs.
        String id = UUID.randomUUID().toString();
        try (var ignored = MDC.putCloseable("correlationId", id)) {
            response.setHeader("X-Correlation-ID", id);
            chain.doFilter(request, response);
        }
    }
}
