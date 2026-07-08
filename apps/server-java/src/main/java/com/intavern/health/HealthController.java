package com.intavern.health;

import com.intavern.common.api.ApiResponse;
import com.intavern.common.web.TraceIdFilter;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class HealthController {

  private final DependencyHealthService dependencyHealthService;

  public HealthController(DependencyHealthService dependencyHealthService) {
    this.dependencyHealthService = dependencyHealthService;
  }

  @GetMapping("/api/health")
  public ApiResponse<Map<String, Object>> health(HttpServletRequest request) {
    return ApiResponse.ok(dependencyHealthService.health(), traceId(request));
  }

  @GetMapping("/api/ready")
  public ApiResponse<Map<String, Object>> ready(HttpServletRequest request) {
    return ApiResponse.ok(dependencyHealthService.ready(), traceId(request));
  }

  private String traceId(HttpServletRequest request) {
    Object traceId = request.getAttribute(TraceIdFilter.MDC_KEY);
    return traceId instanceof String value ? value : "unknown";
  }
}
