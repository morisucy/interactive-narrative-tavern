package com.intavern.world;

import cn.dev33.satoken.annotation.SaCheckPermission;
import cn.dev33.satoken.annotation.SaMode;
import com.intavern.common.api.ApiResponse;
import com.intavern.common.api.ApiResponseFactory;
import com.intavern.common.web.TraceIdFilter;
import com.intavern.security.CurrentUserContext;
import com.intavern.security.PermissionCatalog;
import com.intavern.security.PrivilegedActionGuard;
import com.intavern.world.WorldGovernancePayloads.GovernanceRevisionPayload;
import com.intavern.world.dto.SubmitWorldReviewRequest;
import com.intavern.world.dto.WithdrawWorldReviewRequest;
import com.intavern.world.dto.WorldReviewDecisionRequest;
import com.intavern.world.dto.WorldSafetyActionRequest;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
public class WorldGovernanceController {

  private final WorldGovernanceService governance;
  private final ApiResponseFactory responses;
  private final PrivilegedActionGuard privileged;

  public WorldGovernanceController(
    WorldGovernanceService governance,
    ApiResponseFactory responses,
    PrivilegedActionGuard privileged
  ) {
    this.governance = governance;
    this.responses = responses;
    this.privileged = privileged;
  }

  @GetMapping("/admin/world-governance/revisions")
  @SaCheckPermission(value = {
    PermissionCatalog.WORLD_REVIEW_MANAGE,
    PermissionCatalog.WORLD_SAFETY_BLOCK
  }, mode = SaMode.OR)
  public ApiResponse<List<GovernanceRevisionPayload>> list(
    @RequestParam(required = false) String reviewStatus,
    @RequestParam(required = false) Boolean blocked,
    HttpServletRequest request
  ) {
    return responses.ok(governance.list(reviewStatus, blocked), traceId(request));
  }

  @GetMapping("/admin/world-governance/revisions/{revisionId}")
  @SaCheckPermission(value = {
    PermissionCatalog.WORLD_REVIEW_MANAGE,
    PermissionCatalog.WORLD_SAFETY_BLOCK
  }, mode = SaMode.OR)
  public ApiResponse<GovernanceRevisionPayload> detail(
    @PathVariable String revisionId,
    HttpServletRequest request
  ) {
    return responses.ok(governance.detail(revisionId), traceId(request));
  }

  @PostMapping("/worlds/private/revisions/{revisionId}/publication-reviews")
  @SaCheckPermission(PermissionCatalog.WORLD_PRIVATE_MANAGE)
  public ApiResponse<GovernanceRevisionPayload> submit(
    @PathVariable String revisionId,
    @Valid @RequestBody SubmitWorldReviewRequest body,
    HttpServletRequest request
  ) {
    String traceId = traceId(request);
    return responses.ok(governance.submit(
      CurrentUserContext.require().accountId(), revisionId, body, traceId
    ), traceId);
  }

  @PostMapping("/worlds/private/publication-reviews/{reviewId}/withdraw")
  @SaCheckPermission(PermissionCatalog.WORLD_PRIVATE_MANAGE)
  public ApiResponse<GovernanceRevisionPayload> withdraw(
    @PathVariable String reviewId,
    @Valid @RequestBody WithdrawWorldReviewRequest body,
    HttpServletRequest request
  ) {
    String traceId = traceId(request);
    return responses.ok(governance.withdraw(
      CurrentUserContext.require().accountId(), reviewId, body, traceId
    ), traceId);
  }

  @PostMapping("/admin/world-governance/reviews/{reviewId}/{decision}")
  @SaCheckPermission(PermissionCatalog.WORLD_REVIEW_MANAGE)
  public ApiResponse<GovernanceRevisionPayload> decide(
    @PathVariable String reviewId,
    @PathVariable String decision,
    @Valid @RequestBody WorldReviewDecisionRequest body,
    HttpServletRequest request
  ) {
    privileged.requireRecentPasswordStepUp();
    String traceId = traceId(request);
    return responses.ok(governance.decide(
      CurrentUserContext.require().accountId(), reviewId, decision, body, traceId
    ), traceId);
  }

  @PostMapping("/admin/world-governance/revisions/{revisionId}/safety/{action}")
  @SaCheckPermission(PermissionCatalog.WORLD_SAFETY_BLOCK)
  public ApiResponse<GovernanceRevisionPayload> safety(
    @PathVariable String revisionId,
    @PathVariable String action,
    @Valid @RequestBody WorldSafetyActionRequest body,
    HttpServletRequest request
  ) {
    privileged.requireRecentPasswordStepUp();
    String traceId = traceId(request);
    return responses.ok(governance.safetyAction(
      CurrentUserContext.require().accountId(), revisionId, action, body, traceId
    ), traceId);
  }

  private String traceId(HttpServletRequest request) {
    Object value = request.getAttribute(TraceIdFilter.MDC_KEY);
    return value instanceof String traceId ? traceId : "unknown";
  }
}
