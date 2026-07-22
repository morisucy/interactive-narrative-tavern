package com.intavern.health;

import com.intavern.security.PublicEndpoint;
import com.intavern.common.api.ApiResponse;
import com.intavern.common.api.ApiResponseFactory;
import com.intavern.common.web.TraceIdFilter;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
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
  public ApiResponse<HealthPayloads.Liveness> health(HttpServletRequest request) {
    return responses.ok(dependencyHealthService.liveness(), traceId(request));
  }

  @GetMapping("/api/ready")
  @PublicEndpoint
  public ResponseEntity<ApiResponse<HealthPayloads.Readiness>> ready(HttpServletRequest request) {
    HealthPayloads.Readiness readiness = dependencyHealthService.readiness();
    String traceId = traceId(request);
    if ("READY".equals(readiness.status())) {
      return ResponseEntity.ok(responses.ok(readiness, traceId));
    }
    return ResponseEntity
      .status(HttpStatus.SERVICE_UNAVAILABLE)
      .body(responses.failure("NOT_READY", "核心就绪依赖不可用", readiness, traceId));
  }

  private String traceId(HttpServletRequest request) {
    Object traceId = request.getAttribute(TraceIdFilter.MDC_KEY);
    return traceId instanceof String value ? value : "unknown";
  }
}
