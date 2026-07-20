package com.intavern.generation;

import cn.dev33.satoken.annotation.SaCheckPermission;
import cn.dev33.satoken.annotation.SaMode;
import cn.dev33.satoken.stp.StpUtil;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.intavern.common.api.ApiResponse;
import com.intavern.common.api.ApiResponseFactory;
import com.intavern.common.web.TraceIdFilter;
import com.intavern.security.PermissionCatalog;
import com.intavern.security.CurrentUserContext;
import com.intavern.security.PrivilegedActionGuard;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RequestParam;

@RestController
@RequestMapping("/api/v1/admin/generation-governance")
public class GenerationGovernanceController {

  private final GenerationGovernanceService service;
  private final ApiResponseFactory responses;
  private final PrivilegedActionGuard privilegedActionGuard;

  public GenerationGovernanceController(
    GenerationGovernanceService service,
    ApiResponseFactory responses,
    PrivilegedActionGuard privilegedActionGuard
  ) {
    this.service = service;
    this.responses = responses;
    this.privilegedActionGuard = privilegedActionGuard;
  }

  @GetMapping("/workspace")
  @SaCheckPermission(value = {
    PermissionCatalog.GENERATION_CONFIG_READ,
    PermissionCatalog.PROVIDER_ROUTE_READ,
    PermissionCatalog.GENERATION_ATTEMPT_DIAGNOSTICS_READ
  }, mode = SaMode.OR)
  public ApiResponse<GenerationGovernanceService.Workspace> workspace(HttpServletRequest request) {
    GenerationGovernanceService.Workspace workspace = service.workspace();
    boolean canReadConfig = StpUtil.hasPermission(PermissionCatalog.GENERATION_CONFIG_READ);
    boolean canReadRoutes = StpUtil.hasPermission(PermissionCatalog.PROVIDER_ROUTE_READ);
    workspace = new GenerationGovernanceService.Workspace(
      canReadConfig ? workspace.modelProfileRevisions() : List.of(),
      canReadConfig ? workspace.generationPolicyReleases() : List.of(),
      canReadRoutes ? workspace.providerRoutes() : List.of()
    );
    return responses.ok(workspace, traceId(request));
  }

  @GetMapping("/attempts")
  @SaCheckPermission(PermissionCatalog.GENERATION_ATTEMPT_DIAGNOSTICS_READ)
  public ApiResponse<List<GenerationGovernanceService.GenerationAttemptDiagnostics>> attempts(
    @RequestParam(defaultValue = "50") int limit,
    HttpServletRequest request
  ) {
    return responses.ok(service.listAttemptDiagnostics(limit), traceId(request));
  }

  @PostMapping("/model-profiles/{profileCode}/revisions")
  @SaCheckPermission(PermissionCatalog.MODEL_PROFILE_CREATE)
  public ApiResponse<GenerationGovernanceService.ModelProfileRevisionView> createModelProfileRevision(
    @PathVariable String profileCode,
    @Valid @RequestBody CreateModelProfileRequest body,
    HttpServletRequest request
  ) {
    return responses.ok(service.createModelProfileDraft(
      profileCode,
      new GenerationGovernanceService.CreateModelProfileCommand(
        body.profileName(), body.capabilityTier(), body.outputContract(), body.providerRouteCodes(),
        body.maxTokensPerAttempt(), body.reason()
      ),
      actor(),
      traceId(request)
    ), traceId(request));
  }

  @PostMapping("/model-profile-revisions/{revisionId}/validate")
  @SaCheckPermission(PermissionCatalog.MODEL_PROFILE_VALIDATE)
  public ApiResponse<GenerationGovernanceService.ModelProfileRevisionView> validateModelProfile(
    @PathVariable String revisionId,
    @Valid @RequestBody ReasonRequest body,
    HttpServletRequest request
  ) {
    return responses.ok(service.validateModelProfile(
      revisionId, body.reason(), actor(), traceId(request)
    ), traceId(request));
  }

  @PostMapping("/model-profile-revisions/{revisionId}/activate")
  @SaCheckPermission(PermissionCatalog.MODEL_PROFILE_ACTIVATE)
  public ApiResponse<GenerationGovernanceService.ModelProfileRevisionView> activateModelProfile(
    @PathVariable String revisionId,
    @Valid @RequestBody ReasonRequest body,
    HttpServletRequest request
  ) {
    privilegedActionGuard.requireRecentPasswordStepUp();
    return responses.ok(service.activateModelProfile(
      revisionId, body.reason(), actor(), traceId(request),
      StpUtil.hasPermission(PermissionCatalog.MODEL_PROFILE_RETIRE)
    ), traceId(request));
  }

  @PostMapping("/model-profile-revisions/{revisionId}/retire")
  @SaCheckPermission(PermissionCatalog.MODEL_PROFILE_RETIRE)
  public ApiResponse<GenerationGovernanceService.ModelProfileRevisionView> retireModelProfile(
    @PathVariable String revisionId,
    @Valid @RequestBody ReasonRequest body,
    HttpServletRequest request
  ) {
    privilegedActionGuard.requireRecentPasswordStepUp();
    return responses.ok(service.retireModelProfile(
      revisionId, body.reason(), actor(), traceId(request)
    ), traceId(request));
  }

  @PostMapping("/model-profile-revisions/{revisionId}/reactivate")
  @SaCheckPermission(PermissionCatalog.MODEL_PROFILE_REACTIVATE)
  public ApiResponse<GenerationGovernanceService.ModelProfileRevisionView> reactivateModelProfile(
    @PathVariable String revisionId,
    @Valid @RequestBody ReasonRequest body,
    HttpServletRequest request
  ) {
    privilegedActionGuard.requireRecentPasswordStepUp();
    return responses.ok(service.reactivateModelProfile(
      revisionId, body.reason(), actor(), traceId(request),
      StpUtil.hasPermission(PermissionCatalog.MODEL_PROFILE_RETIRE)
    ), traceId(request));
  }

  @PostMapping("/generation-policies/{policyCode}/releases")
  @SaCheckPermission(PermissionCatalog.GENERATION_POLICY_CREATE)
  public ApiResponse<GenerationGovernanceService.GenerationPolicyReleaseView> createGenerationPolicyRelease(
    @PathVariable String policyCode,
    @Valid @RequestBody CreateGenerationPolicyRequest body,
    HttpServletRequest request
  ) {
    return responses.ok(service.createGenerationPolicyDraft(
      policyCode,
      new GenerationGovernanceService.CreateGenerationPolicyCommand(
        body.policyName(), body.worldSchemaVersion(), body.outputContract(), body.rules(), body.reason()
      ),
      actor(),
      traceId(request)
    ), traceId(request));
  }

  @PostMapping("/generation-policy-releases/{releaseId}/validate")
  @SaCheckPermission(PermissionCatalog.GENERATION_POLICY_VALIDATE)
  public ApiResponse<GenerationGovernanceService.GenerationPolicyReleaseView> validateGenerationPolicy(
    @PathVariable String releaseId,
    @Valid @RequestBody ReasonRequest body,
    HttpServletRequest request
  ) {
    return responses.ok(service.validateGenerationPolicy(
      releaseId, body.reason(), actor(), traceId(request)
    ), traceId(request));
  }

  @PostMapping("/generation-policy-releases/{releaseId}/activate")
  @SaCheckPermission(PermissionCatalog.GENERATION_POLICY_ACTIVATE)
  public ApiResponse<GenerationGovernanceService.GenerationPolicyReleaseView> activateGenerationPolicy(
    @PathVariable String releaseId,
    @Valid @RequestBody ReasonRequest body,
    HttpServletRequest request
  ) {
    privilegedActionGuard.requireRecentPasswordStepUp();
    return responses.ok(service.activateGenerationPolicy(
      releaseId, body.reason(), actor(), traceId(request),
      StpUtil.hasPermission(PermissionCatalog.GENERATION_POLICY_RETIRE)
    ), traceId(request));
  }

  @PostMapping("/generation-policy-releases/{releaseId}/retire")
  @SaCheckPermission(PermissionCatalog.GENERATION_POLICY_RETIRE)
  public ApiResponse<GenerationGovernanceService.GenerationPolicyReleaseView> retireGenerationPolicy(
    @PathVariable String releaseId,
    @Valid @RequestBody ReasonRequest body,
    HttpServletRequest request
  ) {
    privilegedActionGuard.requireRecentPasswordStepUp();
    return responses.ok(service.retireGenerationPolicy(
      releaseId, body.reason(), actor(), traceId(request)
    ), traceId(request));
  }

  @PostMapping("/generation-policy-releases/{releaseId}/reactivate")
  @SaCheckPermission(PermissionCatalog.GENERATION_POLICY_REACTIVATE)
  public ApiResponse<GenerationGovernanceService.GenerationPolicyReleaseView> reactivateGenerationPolicy(
    @PathVariable String releaseId,
    @Valid @RequestBody ReasonRequest body,
    HttpServletRequest request
  ) {
    privilegedActionGuard.requireRecentPasswordStepUp();
    return responses.ok(service.reactivateGenerationPolicy(
      releaseId, body.reason(), actor(), traceId(request),
      StpUtil.hasPermission(PermissionCatalog.GENERATION_POLICY_RETIRE)
    ), traceId(request));
  }

  private String actor() {
    return CurrentUserContext.require().accountId();
  }

  private String traceId(HttpServletRequest request) {
    Object traceId = request.getAttribute(TraceIdFilter.MDC_KEY);
    return traceId instanceof String value ? value : "unknown";
  }

  @JsonIgnoreProperties(ignoreUnknown = false)
  public record CreateModelProfileRequest(
    @NotBlank @Size(max = 100) String profileName,
    @NotBlank String capabilityTier,
    @NotBlank String outputContract,
    @NotNull List<@NotBlank String> providerRouteCodes,
    int maxTokensPerAttempt,
    @NotBlank @Size(max = 500) String reason
  ) {
    @JsonAnySetter
    public void rejectUnknownField(String field, Object value) {
      throw new IllegalArgumentException("Unsupported Model Profile field: " + field);
    }
  }

  @JsonIgnoreProperties(ignoreUnknown = false)
  public record ReasonRequest(@NotBlank @Size(max = 500) String reason) {
  }

  @JsonIgnoreProperties(ignoreUnknown = false)
  public record CreateGenerationPolicyRequest(
    @NotBlank @Size(max = 100) String policyName,
    @NotBlank @Size(max = 100) String worldSchemaVersion,
    @NotBlank String outputContract,
    @NotNull GenerationPolicyRules rules,
    @NotBlank @Size(max = 500) String reason
  ) {
    @JsonAnySetter
    public void rejectUnknownField(String field, Object value) {
      throw new IllegalArgumentException("Unsupported Generation Policy field: " + field);
    }
  }

}
