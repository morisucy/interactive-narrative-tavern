package com.intavern.reference;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.intavern.common.api.ApiResponse;
import com.intavern.common.api.ApiResponseFactory;
import com.intavern.common.error.BusinessException;
import com.intavern.common.error.ErrorCode;
import com.intavern.common.web.TraceIdFilter;
import com.intavern.reference.ReferenceDataService.ActiveReferenceDataBundle;
import com.intavern.reference.persistence.ConfigurationRevisionRecord;
import com.intavern.security.CurrentUserContext;
import com.intavern.security.PermissionCatalog;
import com.intavern.security.PrivilegedActionGuard;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/reference-data")
public class ReferenceDataController {

  private final ReferenceDataService referenceDataService;
  private final ApiResponseFactory responses;
  private final PrivilegedActionGuard privilegedActionGuard;

  public ReferenceDataController(
    ReferenceDataService referenceDataService,
    ApiResponseFactory responses,
    PrivilegedActionGuard privilegedActionGuard
  ) {
    this.referenceDataService = referenceDataService;
    this.responses = responses;
    this.privilegedActionGuard = privilegedActionGuard;
  }

  @GetMapping("/revisions")
  @SaCheckPermission(PermissionCatalog.REFERENCE_CONFIG_READ)
  public ApiResponse<List<ConfigurationRevisionRecord>> revisions(HttpServletRequest request) {
    return responses.ok(referenceDataService.listRevisions(), traceId(request));
  }

  @GetMapping("/revisions/{kind}/{id}")
  @SaCheckPermission(PermissionCatalog.REFERENCE_CONFIG_READ)
  public ApiResponse<ConfigurationRevisionDetail> revision(
    @PathVariable String kind,
    @PathVariable String id,
    HttpServletRequest request
  ) {
    return responses.ok(
      referenceDataService.inspect(ConfigurationKind.parse(kind), id),
      traceId(request)
    );
  }

  @GetMapping("/active")
  @SaCheckPermission(PermissionCatalog.REFERENCE_CONFIG_READ)
  public ApiResponse<ActiveReferenceDataBundle> active(
    @RequestParam(defaultValue = "EMBERFALL") String worldCode,
    @RequestParam(defaultValue = "STANDARD_LOCAL") String modelProfileCode,
    @RequestParam(defaultValue = "FREE") String quotaPlanCode,
    HttpServletRequest request
  ) {
    return responses.ok(
      referenceDataService.resolveActiveBundle(worldCode, modelProfileCode, quotaPlanCode),
      traceId(request)
    );
  }

  @PostMapping("/revisions/{kind}/{id}/validate")
  @SaCheckPermission(PermissionCatalog.REFERENCE_CONFIG_VALIDATE)
  public ApiResponse<ConfigurationRevisionRecord> validate(
    @PathVariable String kind,
    @PathVariable String id,
    HttpServletRequest request
  ) {
    ConfigurationKind configurationKind = mutableReferenceKind(kind);
    return responses.ok(
      referenceDataService.validate(configurationKind, id, CurrentUserContext.require().accountId(), traceId(request)),
      traceId(request)
    );
  }

  @PostMapping("/revisions/{kind}/{id}/activate")
  @SaCheckPermission(PermissionCatalog.REFERENCE_CONFIG_ACTIVATE)
  public ApiResponse<ConfigurationRevisionRecord> activate(
    @PathVariable String kind,
    @PathVariable String id,
    HttpServletRequest request
  ) {
    ConfigurationKind configurationKind = mutableReferenceKind(kind);
    privilegedActionGuard.requireRecentPasswordStepUp();
    return responses.ok(
      referenceDataService.activate(configurationKind, id, CurrentUserContext.require().accountId(), traceId(request)),
      traceId(request)
    );
  }

  @PostMapping("/revisions/{kind}/{id}/retire")
  @SaCheckPermission(PermissionCatalog.REFERENCE_CONFIG_RETIRE)
  public ApiResponse<ConfigurationRevisionRecord> retire(
    @PathVariable String kind,
    @PathVariable String id,
    HttpServletRequest request
  ) {
    ConfigurationKind configurationKind = mutableReferenceKind(kind);
    privilegedActionGuard.requireRecentPasswordStepUp();
    return responses.ok(
      referenceDataService.retire(configurationKind, id, CurrentUserContext.require().accountId(), traceId(request)),
      traceId(request)
    );
  }

  private ConfigurationKind mutableReferenceKind(String rawKind) {
    ConfigurationKind kind = ConfigurationKind.parse(rawKind);
    if (kind == ConfigurationKind.QUOTA_PLAN_REVISION
      || kind == ConfigurationKind.MODEL_PROFILE_REVISION
      || kind == ConfigurationKind.GENERATION_POLICY_RELEASE) {
      throw new BusinessException(ErrorCode.VALIDATION_FAILED);
    }
    return kind;
  }

  private String traceId(HttpServletRequest request) {
    Object traceId = request.getAttribute(TraceIdFilter.MDC_KEY);
    return traceId instanceof String value ? value : "unknown";
  }
}
