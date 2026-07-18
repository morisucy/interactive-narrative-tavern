package com.intavern.common.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Rejects mutating requests while the cutover lock is present. Readiness and
 * health endpoints stay available so the cutover runner can report failure
 * without reopening the application write surface.
 */
@Component
public class MaintenanceModeFilter extends OncePerRequestFilter {

  private final String lockFile;

  public MaintenanceModeFilter(
    @Value("${intavern.maintenance.lock-file:}") String lockFile
  ) {
    this.lockFile = lockFile == null ? "" : lockFile.trim();
  }

  @Override
  protected void doFilterInternal(
    HttpServletRequest request,
    HttpServletResponse response,
    FilterChain filterChain
  ) throws ServletException, IOException {
    if (!isLocked() || isReadOnlyRequest(request)) {
      filterChain.doFilter(request, response);
      return;
    }
    response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
    response.setContentType("application/json");
    response.setCharacterEncoding("UTF-8");
    String traceId = request.getAttribute(TraceIdFilter.MDC_KEY) instanceof String value ? value : "unknown";
    response.getWriter().write(
      "{\"code\":\"MAINTENANCE_MODE\",\"message\":\"服务正在维护中，请稍后重试。\",\"data\":null,\"traceId\":\""
        + escape(traceId) + "\"}"
    );
  }

  private boolean isLocked() {
    return !lockFile.isBlank() && Files.exists(Path.of(lockFile));
  }

  private boolean isReadOnlyRequest(HttpServletRequest request) {
    String method = request.getMethod();
    if ("GET".equalsIgnoreCase(method) || "HEAD".equalsIgnoreCase(method) || "OPTIONS".equalsIgnoreCase(method)) {
      return true;
    }
    String path = request.getRequestURI();
    return path.equals("/api/health")
      || path.equals("/api/ready")
      || path.startsWith("/actuator/")
      || path.equals("/actuator");
  }

  private String escape(String value) {
    return value.replace("\\", "\\\\").replace("\"", "\\\"");
  }
}
