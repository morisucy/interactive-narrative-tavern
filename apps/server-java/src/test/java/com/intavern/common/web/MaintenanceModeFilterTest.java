package com.intavern.common.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class MaintenanceModeFilterTest {

  @Test
  void rejectsMutationsWhileLockExistsButAllowsHealth() throws Exception {
    Path lock = Files.createTempFile("intavern-maintenance", ".lock");
    try {
      MaintenanceModeFilter filter = new MaintenanceModeFilter(lock.toString());

      MockHttpServletRequest write = new MockHttpServletRequest("POST", "/api/v1/adventures");
      MockHttpServletResponse writeResponse = new MockHttpServletResponse();
      filter.doFilter(write, writeResponse, new MockFilterChain());
      assertThat(writeResponse.getStatus()).isEqualTo(503);
      assertThat(writeResponse.getContentAsString()).contains("MAINTENANCE_MODE");

      MockHttpServletRequest health = new MockHttpServletRequest("GET", "/api/ready");
      MockHttpServletResponse healthResponse = new MockHttpServletResponse();
      MockFilterChain healthChain = new MockFilterChain();
      filter.doFilter(health, healthResponse, healthChain);
      assertThat(healthChain.getRequest()).isSameAs(health);
      assertThat(healthResponse.getStatus()).isEqualTo(200);
    } finally {
      Files.deleteIfExists(lock);
    }
  }
}
