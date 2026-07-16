package com.intavern.reference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class ConfigurationRevisionLifecycleTest {

  @Test
  void followsThePublicationLifecycle() {
    assertThat(ConfigurationLifecycle.DRAFT.validate()).isEqualTo(ConfigurationLifecycle.VALIDATED);
    assertThat(ConfigurationLifecycle.VALIDATED.activate()).isEqualTo(ConfigurationLifecycle.ACTIVE);
    assertThat(ConfigurationLifecycle.ACTIVE.retire()).isEqualTo(ConfigurationLifecycle.RETIRED);
    assertThat(ConfigurationLifecycle.RETIRED.activate()).isEqualTo(ConfigurationLifecycle.ACTIVE);
  }

  @Test
  void rejectsSkippingValidationAndEditingPublishedRevisions() {
    assertThatThrownBy(ConfigurationLifecycle.DRAFT::activate)
      .isInstanceOf(IllegalStateException.class)
      .hasMessageContaining("VALIDATED");
    assertThatThrownBy(ConfigurationLifecycle.ACTIVE::validate)
      .isInstanceOf(IllegalStateException.class)
      .hasMessageContaining("DRAFT");
    assertThat(ConfigurationLifecycle.ACTIVE.isImmutable()).isTrue();
    assertThat(ConfigurationLifecycle.RETIRED.isImmutable()).isTrue();
    assertThat(ConfigurationLifecycle.DRAFT.isImmutable()).isFalse();
  }
}
