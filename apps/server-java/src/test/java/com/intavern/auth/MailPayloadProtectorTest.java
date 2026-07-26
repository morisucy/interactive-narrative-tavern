package com.intavern.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.intavern.auth.MailPayloadProtector.Binding;
import com.intavern.auth.MailPayloadProtector.ProtectedPayload;
import com.intavern.auth.MailPayloadProtector.RecoveredPayload;
import com.intavern.config.AccountMailJobProperties;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.List;
import org.junit.jupiter.api.Test;

class MailPayloadProtectorTest {

  private static final String ACTIVE_KEY =
    "active:AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8=";
  private static final Binding BINDING = new Binding(
    "delivery-1",
    "account-1",
    MailDeliveryPurpose.EMAIL_VERIFICATION,
    "token-reference-1",
    Instant.parse("2026-07-23T02:00:00Z")
  );
  private static final Instant RECOVERABLE_UNTIL = Instant.parse("2026-07-23T02:00:00Z");

  @Test
  void activeKeyProtectsAndRecoversOnlyTheMailSecrets() {
    MailPayloadProtector protector = protector("active", ACTIVE_KEY);

    ProtectedPayload protectedPayload = protector.protect(
      BINDING,
      "player@example.com",
      "raw-verification-token",
      RECOVERABLE_UNTIL
    );
    RecoveredPayload recovered = protector.recover(BINDING, protectedPayload);

    assertThat(protectedPayload.formatVersion()).isEqualTo(1);
    assertThat(protectedPayload.keyId()).isEqualTo("active");
    assertThat(protectedPayload.nonce()).hasSize(12);
    assertThat(protectedPayload.ciphertext()).isNotEmpty();
    assertThat(protectedPayload.recoverableUntil()).isEqualTo(RECOVERABLE_UNTIL);
    assertThat(recovered).isEqualTo(new RecoveredPayload(
      "player@example.com",
      "raw-verification-token"
    ));
  }

  @Test
  void repeatedProtectionUsesFreshNoncesAndDefensiveByteArrays() {
    MailPayloadProtector protector = protector("active", ACTIVE_KEY);

    ProtectedPayload first = protector.protect(
      BINDING, "player@example.com", "raw-verification-token", RECOVERABLE_UNTIL
    );
    ProtectedPayload second = protector.protect(
      BINDING, "player@example.com", "raw-verification-token", RECOVERABLE_UNTIL
    );

    assertThat(first.nonce()).isNotEqualTo(second.nonce());
    assertThat(first.ciphertext()).isNotEqualTo(second.ciphertext());

    byte[] exposedNonce = first.nonce();
    byte[] exposedCiphertext = first.ciphertext();
    exposedNonce[0] ^= 1;
    exposedCiphertext[0] ^= 1;

    assertThat(protector.recover(BINDING, first)).isEqualTo(
      new RecoveredPayload("player@example.com", "raw-verification-token")
    );
  }

  @Test
  void rotatedKeyringDecryptsOldPayloadsWhileOnlyTheActiveKeyEncryptsNewOnes() {
    String oldKey = encodedKey("old", (byte) 7);
    String newKey = encodedKey("new", (byte) 9);
    MailPayloadProtector beforeRotation = protector("old", oldKey + "," + newKey);
    ProtectedPayload oldPayload = beforeRotation.protect(
      BINDING, "player@example.com", "old-token", RECOVERABLE_UNTIL
    );
    MailPayloadProtector afterRotation = protector("new", oldKey + "," + newKey);

    ProtectedPayload newPayload = afterRotation.protect(
      BINDING, "player@example.com", "new-token", RECOVERABLE_UNTIL
    );

    assertThat(oldPayload.keyId()).isEqualTo("old");
    assertThat(afterRotation.recover(BINDING, oldPayload).rawToken()).isEqualTo("old-token");
    assertThat(newPayload.keyId()).isEqualTo("new");
  }

  @Test
  void persistedMillisecondTimestampsRecoverPayloadProtectedWithFinerClockPrecision() {
    MailPayloadProtector protector = protector("active", ACTIVE_KEY);
    Binding highPrecisionBinding = new Binding(
      BINDING.deliveryId(),
      BINDING.accountId(),
      BINDING.purpose(),
      BINDING.tokenReferenceId(),
      BINDING.expiresAt().plusNanos(456_789)
    );
    Instant highPrecisionRecovery = RECOVERABLE_UNTIL.plusNanos(987_654);
    ProtectedPayload protectedPayload = protector.protect(
      highPrecisionBinding, "player@example.com", "raw-token", highPrecisionRecovery
    );
    Binding persistedBinding = new Binding(
      highPrecisionBinding.deliveryId(),
      highPrecisionBinding.accountId(),
      highPrecisionBinding.purpose(),
      highPrecisionBinding.tokenReferenceId(),
      highPrecisionBinding.expiresAt().truncatedTo(ChronoUnit.MILLIS)
    );
    ProtectedPayload persistedPayload = copyOf(
      protectedPayload.formatVersion(),
      protectedPayload.keyId(),
      protectedPayload.nonce(),
      protectedPayload.ciphertext(),
      protectedPayload.recoverableUntil().truncatedTo(ChronoUnit.MILLIS)
    );

    assertThat(protector.recover(persistedBinding, persistedPayload)).isEqualTo(
      new RecoveredPayload("player@example.com", "raw-token")
    );
  }

  @Test
  void everyRequiredBindingFieldIsAuthenticatedAsAssociatedData() {
    MailPayloadProtector protector = protector("active", ACTIVE_KEY);
    ProtectedPayload payload = protector.protect(
      BINDING, "player@example.com", "raw-verification-token", RECOVERABLE_UNTIL
    );
    List<Binding> changedBindings = List.of(
      new Binding(
        "delivery-2", BINDING.accountId(), BINDING.purpose(),
        BINDING.tokenReferenceId(), BINDING.expiresAt()
      ),
      new Binding(
        BINDING.deliveryId(), "account-2", BINDING.purpose(),
        BINDING.tokenReferenceId(), BINDING.expiresAt()
      ),
      new Binding(
        BINDING.deliveryId(), BINDING.accountId(), MailDeliveryPurpose.PASSWORD_RESET,
        BINDING.tokenReferenceId(), BINDING.expiresAt()
      ),
      new Binding(
        BINDING.deliveryId(), BINDING.accountId(), BINDING.purpose(),
        "token-reference-2", BINDING.expiresAt()
      ),
      new Binding(
        BINDING.deliveryId(), BINDING.accountId(), BINDING.purpose(),
        BINDING.tokenReferenceId(), BINDING.expiresAt().plusMillis(1)
      )
    );

    for (Binding changedBinding : changedBindings) {
      assertProtectionFailure(() -> protector.recover(changedBinding, payload));
    }

    ProtectedPayload changedVersion = copyOf(2, payload.keyId(), payload.nonce(),
      payload.ciphertext(), payload.recoverableUntil());
    assertProtectionFailure(() -> protector.recover(BINDING, changedVersion));
  }

  @Test
  void ciphertextNonceRecoveryWindowAndKeyIdTamperingFailClosed() {
    MailPayloadProtector protector = protector("active", ACTIVE_KEY);
    ProtectedPayload payload = protector.protect(
      BINDING, "player@example.com", "raw-verification-token", RECOVERABLE_UNTIL
    );
    byte[] changedCiphertext = payload.ciphertext();
    changedCiphertext[0] ^= 1;
    byte[] changedNonce = payload.nonce();
    changedNonce[0] ^= 1;

    List<ProtectedPayload> changedPayloads = List.of(
      copyOf(payload.formatVersion(), payload.keyId(), payload.nonce(),
        changedCiphertext, payload.recoverableUntil()),
      copyOf(payload.formatVersion(), payload.keyId(), changedNonce,
        payload.ciphertext(), payload.recoverableUntil()),
      copyOf(payload.formatVersion(), payload.keyId(), payload.nonce(),
        payload.ciphertext(), payload.recoverableUntil().plusSeconds(1)),
      copyOf(payload.formatVersion(), "removed-key", payload.nonce(),
        payload.ciphertext(), payload.recoverableUntil())
    );

    for (ProtectedPayload changedPayload : changedPayloads) {
      assertProtectionFailure(() -> protector.recover(BINDING, changedPayload));
    }
  }

  @Test
  void invalidOrIncompleteKeyringsFailClosedWithoutEchoingConfiguration() {
    String secretConfiguration = "secret-key:not-base64-secret-material";
    List<AccountMailJobProperties> invalidConfigurations = List.of(
      new AccountMailJobProperties("active", ""),
      new AccountMailJobProperties("missing", ACTIVE_KEY),
      new AccountMailJobProperties("secret-key", secretConfiguration),
      new AccountMailJobProperties("active", encodedKey("active", (byte) 1)
        + "," + encodedKey("active", (byte) 2)),
      new AccountMailJobProperties(
        "short", "short:" + Base64.getEncoder().encodeToString(new byte[16])
      )
    );

    for (AccountMailJobProperties properties : invalidConfigurations) {
      assertThatThrownBy(() -> new MailPayloadProtector(properties))
        .isInstanceOf(MailPayloadProtector.MailPayloadProtectionException.class)
        .hasMessage("Account mail payload protection configuration is invalid")
        .hasMessageNotContaining(secretConfiguration)
        .hasNoCause();
    }
  }

  @Test
  void protectionFailuresNeverEchoSecretsCiphertextOrProviderDetails() {
    String recipient = "sensitive-player@example.com";
    String token = "sensitive-raw-token";
    String providerDetail = "smtp.provider.example private rejection";
    MailPayloadProtector protector = protector("active", ACTIVE_KEY);
    ProtectedPayload payload = protector.protect(
      BINDING, recipient, token, RECOVERABLE_UNTIL
    );
    byte[] changedCiphertext = payload.ciphertext();
    changedCiphertext[0] ^= 1;
    String encodedCiphertext = Base64.getEncoder().encodeToString(changedCiphertext);
    ProtectedPayload changedPayload = copyOf(
      payload.formatVersion(),
      payload.keyId(),
      payload.nonce(),
      changedCiphertext,
      payload.recoverableUntil()
    );

    assertThatThrownBy(() -> protector.recover(BINDING, changedPayload))
      .isInstanceOf(MailPayloadProtector.MailPayloadProtectionException.class)
      .hasMessage("Account mail payload protection failed")
      .hasMessageNotContaining(recipient)
      .hasMessageNotContaining(token)
      .hasMessageNotContaining(encodedCiphertext)
      .hasMessageNotContaining(providerDetail)
      .hasNoCause();
  }

  @Test
  void secretBearingValueObjectsHaveRedactedLogRepresentations() {
    String keyring = "active:sensitive-key-material";
    AccountMailJobProperties properties = new AccountMailJobProperties("active", keyring);
    RecoveredPayload recovered = new RecoveredPayload(
      "sensitive-player@example.com",
      "sensitive-raw-token"
    );

    assertThat(properties.toString())
      .doesNotContain(keyring)
      .doesNotContain("sensitive-key-material");
    assertThat(recovered.toString())
      .doesNotContain(recovered.recipient())
      .doesNotContain(recovered.rawToken());
  }

  private MailPayloadProtector protector(String activeKeyId, String keyring) {
    return new MailPayloadProtector(new AccountMailJobProperties(activeKeyId, keyring));
  }

  private String encodedKey(String keyId, byte value) {
    byte[] key = new byte[32];
    java.util.Arrays.fill(key, value);
    return keyId + ":" + Base64.getEncoder().encodeToString(key);
  }

  private ProtectedPayload copyOf(
    int formatVersion,
    String keyId,
    byte[] nonce,
    byte[] ciphertext,
    Instant recoverableUntil
  ) {
    return new ProtectedPayload(
      formatVersion,
      keyId,
      nonce,
      ciphertext,
      recoverableUntil
    );
  }

  private void assertProtectionFailure(Runnable operation) {
    assertThatThrownBy(operation::run)
      .isInstanceOf(MailPayloadProtector.MailPayloadProtectionException.class)
      .hasMessage("Account mail payload protection failed")
      .hasNoCause();
  }
}
