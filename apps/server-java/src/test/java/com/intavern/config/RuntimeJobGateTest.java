package com.intavern.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.intavern.config.RuntimeRoleProperties.RuntimeRole;
import org.junit.jupiter.api.Test;

class RuntimeJobGateTest {

  @Test
  void missingRuntimeRoleDefaultsToCombinedJobConsumption() {
    RuntimeJobGate gate = new RuntimeJobGate(new RuntimeRoleProperties(null));

    assertThat(gate.allowsPersistentJobConsumption()).isTrue();
  }

  @Test
  void apiRoleDoesNotConsumePersistentJobs() {
    RuntimeJobGate gate = new RuntimeJobGate(new RuntimeRoleProperties(RuntimeRole.API));

    assertThat(gate.allowsPersistentJobConsumption()).isFalse();
  }

  @Test
  void combinedAndWorkerRolesConsumePersistentJobs() {
    for (RuntimeRole role : new RuntimeRole[] {RuntimeRole.COMBINED, RuntimeRole.WORKER}) {
      RuntimeJobGate gate = new RuntimeJobGate(new RuntimeRoleProperties(role));

      assertThat(gate.allowsPersistentJobConsumption()).isTrue();
    }
  }
}
