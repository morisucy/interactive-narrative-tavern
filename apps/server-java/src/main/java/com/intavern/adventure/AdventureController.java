package com.intavern.adventure;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.intavern.adventure.AdventurePayloads.AdventurePayload;
import com.intavern.adventure.AdventurePayloads.AdventureOptionPayload;
import com.intavern.adventure.AdventurePayloads.GenerationAttemptPayload;
import com.intavern.adventure.dto.CreateAdventureRequest;
import com.intavern.adventure.dto.CreateLegacySuccessorRequest;
import com.intavern.adventure.dto.ChangeModelProfileRequest;
import com.intavern.adventure.dto.StartOpeningRequest;
import com.intavern.adventure.dto.SubmitIntentRequest;
import com.intavern.common.api.ApiResponse;
import com.intavern.common.api.ApiResponseFactory;
import com.intavern.common.web.TraceIdFilter;
import com.intavern.security.CurrentUserContext;
import com.intavern.security.PermissionCatalog;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponses;

@RestController
@RequestMapping("/api/v1/adventures")
public class AdventureController {

  private final AdventureService adventureService;
  private final ApiResponseFactory responses;

  public AdventureController(AdventureService adventureService, ApiResponseFactory responses) {
    this.adventureService = adventureService;
    this.responses = responses;
  }

  @GetMapping
  @SaCheckPermission(PermissionCatalog.ADVENTURE_PLAY)
  public ApiResponse<List<AdventurePayload>> list(HttpServletRequest request) {
    return responses.ok(
      adventureService.list(CurrentUserContext.require()),
      traceId(request)
    );
  }

  @GetMapping("/options")
  @SaCheckPermission(PermissionCatalog.ADVENTURE_PLAY)
  public ApiResponse<List<AdventureOptionPayload>> options(HttpServletRequest request) {
    return responses.ok(
      adventureService.options(CurrentUserContext.require()),
      traceId(request)
    );
  }

  @GetMapping("/{adventureId}")
  @SaCheckPermission(PermissionCatalog.ADVENTURE_PLAY)
  public ApiResponse<AdventurePayload> detail(
    @PathVariable String adventureId,
    HttpServletRequest request
  ) {
    return responses.ok(
      adventureService.detail(CurrentUserContext.require(), adventureId),
      traceId(request)
    );
  }

  @PostMapping
  @SaCheckPermission(PermissionCatalog.ADVENTURE_PLAY)
  public ApiResponse<AdventurePayload> create(
    @Valid @RequestBody CreateAdventureRequest body,
    HttpServletRequest request
  ) {
    return responses.ok(
      adventureService.createDraft(CurrentUserContext.require(), body),
      traceId(request)
    );
  }

  @PostMapping("/{predecessorAdventureId}/legacy-successor")
  @SaCheckPermission(PermissionCatalog.ADVENTURE_PLAY)
  @ApiResponses({
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "Legacy successor created or replayed"),
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
      responseCode = "409",
      description = "Predecessor lifecycle, command fingerprint, or existing successor conflict"
    )
  })
  public ApiResponse<AdventurePayload> createLegacySuccessor(
    @PathVariable String predecessorAdventureId,
    @Valid @RequestBody CreateLegacySuccessorRequest body,
    HttpServletRequest request
  ) {
    return responses.ok(
      adventureService.createLegacySuccessor(
        CurrentUserContext.require(), predecessorAdventureId, body
      ),
      traceId(request)
    );
  }

  @PatchMapping("/{adventureId}/model-profile")
  @SaCheckPermission(PermissionCatalog.ADVENTURE_PLAY)
  public ApiResponse<AdventurePayload> changeModelProfile(
    @PathVariable String adventureId,
    @Valid @RequestBody ChangeModelProfileRequest body,
    HttpServletRequest request
  ) {
    return responses.ok(
      adventureService.changeModelProfile(CurrentUserContext.require(), adventureId, body),
      traceId(request)
    );
  }

  @PostMapping("/{adventureId}/opening-attempts")
  @SaCheckPermission(PermissionCatalog.ADVENTURE_PLAY)
  public ApiResponse<GenerationAttemptPayload> opening(
    @PathVariable String adventureId,
    @Valid @RequestBody StartOpeningRequest body,
    HttpServletRequest request
  ) {
    String traceId = traceId(request);
    return responses.ok(
      adventureService.startOpening(CurrentUserContext.require(), adventureId, body, traceId),
      traceId
    );
  }

  @PostMapping("/{adventureId}/intents")
  @SaCheckPermission(PermissionCatalog.ADVENTURE_PLAY)
  @ApiResponses({
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "Intent accepted"),
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
      responseCode = "409",
      description = "Adventure version or active Attempt conflict",
      content = @Content(schema = @Schema(implementation = AdventureConflictResponse.class))
    )
  })
  public ApiResponse<GenerationAttemptPayload> submitIntent(
    @PathVariable String adventureId,
    @Valid @RequestBody SubmitIntentRequest body,
    HttpServletRequest request
  ) {
    String traceId = traceId(request);
    return responses.ok(
      adventureService.submitIntent(CurrentUserContext.require(), adventureId, body, traceId),
      traceId
    );
  }

  @GetMapping("/{adventureId}/attempts/by-command/{commandId}")
  @SaCheckPermission(PermissionCatalog.ADVENTURE_PLAY)
  public ApiResponse<GenerationAttemptPayload> attemptByCommand(
    @PathVariable String adventureId,
    @PathVariable String commandId,
    HttpServletRequest request
  ) {
    return responses.ok(
      adventureService.attemptByCommand(CurrentUserContext.require(), adventureId, commandId),
      traceId(request)
    );
  }

  @GetMapping("/{adventureId}/attempts/active")
  @SaCheckPermission(PermissionCatalog.ADVENTURE_PLAY)
  public ApiResponse<GenerationAttemptPayload> activeAttempt(
    @PathVariable String adventureId,
    HttpServletRequest request
  ) {
    return responses.ok(
      adventureService.activeAttempt(CurrentUserContext.require(), adventureId),
      traceId(request)
    );
  }

  @PostMapping("/{adventureId}/attempts/by-command/{commandId}/cancellation")
  @SaCheckPermission(PermissionCatalog.ADVENTURE_PLAY)
  public ApiResponse<GenerationAttemptPayload> cancelByCommand(
    @PathVariable String adventureId,
    @PathVariable String commandId,
    HttpServletRequest request
  ) {
    return responses.ok(
      adventureService.cancelByCommand(CurrentUserContext.require(), adventureId, commandId),
      traceId(request)
    );
  }

  private String traceId(HttpServletRequest request) {
    Object traceId = request.getAttribute(TraceIdFilter.MDC_KEY);
    return traceId instanceof String value ? value : "unknown";
  }
}
