package com.intavern.common.error;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.intavern.common.api.ApiResponseFactory;
import com.intavern.common.web.TraceIdFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

class GlobalExceptionHandlerTest {

  private MockMvc mockMvc;

  @BeforeEach
  void setUp() {
    ApiResponseFactory responses = new ApiResponseFactory(
      Clock.fixed(Instant.parse("2026-07-09T12:00:00Z"), ZoneOffset.UTC)
    );
    this.mockMvc = MockMvcBuilders
      .standaloneSetup(new ProbeController())
      .setControllerAdvice(new GlobalExceptionHandler(responses))
      .addFilters(new TraceIdFilter())
      .build();
  }

  @Test
  void mapsBusinessExceptionToStableEnvelope() throws Exception {
    mockMvc.perform(get("/probe/business-error").header("X-Trace-Id", "trace-from-test"))
      .andExpect(status().isBadRequest())
      .andExpect(header().string("X-Trace-Id", "trace-from-test"))
      .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
      .andExpect(jsonPath("$.message").value("请求参数不合法"))
      .andExpect(jsonPath("$.data").doesNotExist())
      .andExpect(jsonPath("$.traceId").value("trace-from-test"))
      .andExpect(jsonPath("$.timestamp").value(1_783_598_400_000L));
  }

  @Test
  void mapsMissingRequestParameterToValidationEnvelope() throws Exception {
    mockMvc.perform(get("/probe/required-query").header("X-Trace-Id", "missing-query-trace"))
      .andExpect(status().isBadRequest())
      .andExpect(header().string("X-Trace-Id", "missing-query-trace"))
      .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
      .andExpect(jsonPath("$.message").value("请求参数不合法"))
      .andExpect(jsonPath("$.data").doesNotExist())
      .andExpect(jsonPath("$.traceId").value("missing-query-trace"));
  }

  @Test
  void committedEventStreamFailureDoesNotCreateAJsonEnvelope() {
    ApiResponseFactory responses = mock(ApiResponseFactory.class);
    GlobalExceptionHandler handler = new GlobalExceptionHandler(responses);
    HttpServletRequest request = mock(HttpServletRequest.class);
    HttpServletResponse response = mock(HttpServletResponse.class);
    when(request.getAttribute(TraceIdFilter.MDC_KEY)).thenReturn("sse-trace");
    when(response.isCommitted()).thenReturn(true);
    when(response.getContentType()).thenReturn("text/event-stream;charset=UTF-8");

    assertThat(handler.handleUnexpectedException(
      new IllegalStateException("client disconnected"), request, response
    )).isNull();
    verifyNoInteractions(responses);
  }

  @RestController
  public static class ProbeController {
    @GetMapping("/probe/business-error")
    public void businessError() {
      throw new BusinessException(ErrorCode.VALIDATION_FAILED);
    }

    @GetMapping("/probe/required-query")
    public void requiredQuery(@RequestParam String value) {
    }
  }
}
