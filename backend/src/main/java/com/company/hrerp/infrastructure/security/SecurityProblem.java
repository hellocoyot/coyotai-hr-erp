package com.company.hrerp.infrastructure.security;

import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.slf4j.MDC;

final class SecurityProblem {
    private SecurityProblem() {}
    static void write(HttpServletResponse response, int status, String code) throws IOException {
        response.setStatus(status);
        response.setContentType("application/problem+json");
        response.getWriter().write("{\"status\":" + status + ",\"code\":\"" + code
                + "\",\"correlationId\":\"" + MDC.get("correlationId") + "\"}");
    }
}
