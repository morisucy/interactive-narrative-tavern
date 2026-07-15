package com.intavern.health;

import com.intavern.security.PublicEndpoint;
import com.intavern.common.api.ApiResponse;
import com.intavern.common.api.ApiResponseFactory;
import com.intavern.common.web.TraceIdFilter;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class HealthController {

  private final DependencyHealthService dependencyHealthService;
  private final ApiResponseFactory responses;

  public HealthController(DependencyHealthService dependencyHealthService, ApiResponseFactory responses) {
    this.dependencyHealthService = dependencyHealthService;
    this.responses = responses;
  }

  @GetMapping("/api/health")
  @PublicEndpoint
  public ApiResponse<Map<String, Object>> health(HttpServletRequest request) {
    return responses.ok(dependencyHealthService.health(), traceId(request));
  }

  @GetMapping("/api/ready")
  @PublicEndpoint
  public ApiResponse<Map<String, Object>> ready(HttpServletRequest request) {
    return responses.ok(dependencyHealthService.ready(), traceId(request));
  }

  private String traceId(HttpServletRequest request) {
    Object traceId = request.getAttribute(TraceIdFilter.MDC_KEY);
    return traceId instanceof String value ? value : "unknown";
  }
}
