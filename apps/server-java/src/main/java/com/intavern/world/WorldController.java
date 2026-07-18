package com.intavern.world;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.intavern.common.api.ApiResponse;
import com.intavern.common.api.ApiResponseFactory;
import com.intavern.common.web.TraceIdFilter;
import com.intavern.security.CurrentUserContext;
import com.intavern.security.PermissionCatalog;
import com.intavern.world.WorldPayloads.CustomWorldUploadPayload;
import com.intavern.world.WorldPayloads.PrivateWorldRevisionPayload;
import com.intavern.world.dto.CreateCustomWorldRequest;
import com.intavern.world.dto.CreateStructuredWorldRequest;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1/worlds/private")
public class WorldController {

  private final WorldService worlds;
  private final ApiResponseFactory responses;

  public WorldController(WorldService worlds, ApiResponseFactory responses) {
    this.worlds = worlds;
    this.responses = responses;
  }

  @GetMapping
  @SaCheckPermission(PermissionCatalog.WORLD_PRIVATE_MANAGE)
  public ApiResponse<List<PrivateWorldRevisionPayload>> list(HttpServletRequest request) {
    return responses.ok(worlds.list(CurrentUserContext.require()), traceId(request));
  }

  @PostMapping
  @SaCheckPermission(PermissionCatalog.WORLD_PRIVATE_MANAGE)
  public ApiResponse<PrivateWorldRevisionPayload> createStructured(
    @Valid @RequestBody CreateStructuredWorldRequest body,
    HttpServletRequest request
  ) {
    return responses.ok(worlds.createFromStructured(CurrentUserContext.require(), body), traceId(request));
  }

  @PostMapping("/generate")
  @SaCheckPermission(PermissionCatalog.WORLD_PRIVATE_MANAGE)
  public ApiResponse<PrivateWorldRevisionPayload> generate(
    @Valid @RequestBody CreateCustomWorldRequest body,
    HttpServletRequest request
  ) {
    return responses.ok(worlds.createFromText(CurrentUserContext.require(), body), traceId(request));
  }

  @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  @SaCheckPermission(PermissionCatalog.WORLD_PRIVATE_MANAGE)
  public ApiResponse<PrivateWorldRevisionPayload> upload(
    @RequestPart("file") MultipartFile file,
    @RequestParam String commandId,
    @RequestParam String modelProfileCode,
    @RequestParam(required = false) String worldId,
    HttpServletRequest request
  ) throws Exception {
    return responses.ok(worlds.createFromFile(
      CurrentUserContext.require(), commandId, modelProfileCode, worldId, file.getOriginalFilename(), file.getContentType(), file.getBytes()
    ), traceId(request));
  }

  @GetMapping("/uploads/{uploadId}")
  @SaCheckPermission(PermissionCatalog.WORLD_PRIVATE_MANAGE)
  public ApiResponse<CustomWorldUploadPayload> uploadStatus(
    @PathVariable String uploadId,
    HttpServletRequest request
  ) {
    return responses.ok(worlds.upload(CurrentUserContext.require(), uploadId), traceId(request));
  }

  private String traceId(HttpServletRequest request) {
    Object value = request.getAttribute(TraceIdFilter.MDC_KEY);
    return value instanceof String traceId ? traceId : "unknown";
  }
}
