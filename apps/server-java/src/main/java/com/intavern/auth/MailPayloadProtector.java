package com.intavern.auth;

import com.intavern.config.AccountMailJobProperties;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/** Encrypts the minimal secrets required to recover an Account mail delivery job. */
@Component
public final class MailPayloadProtector {

  public static final int CURRENT_FORMAT_VERSION = 1;

  private static final String CIPHER_TRANSFORMATION = "AES/GCM/NoPadding";
  private static final int AES_256_KEY_BYTES = 32;
  private static final int GCM_NONCE_BYTES = 12;
  private static final int GCM_TAG_BITS = 128;
  private static final int MAX_RECIPIENT_BYTES = 1_024;
  private static final int MAX_TOKEN_BYTES = 16_384;
  private static final Pattern KEY_ID = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._-]{0,127}");
  private static final String CONFIGURATION_FAILURE_MESSAGE =
    "Account mail payload protection configuration is invalid";
  private static final String PROTECTION_FAILURE_MESSAGE =
    "Account mail payload protection failed";

  private final String activeKeyId;
  private final Map<String, SecretKey> keys;
  private final SecureRandom secureRandom;

  @Autowired
  public MailPayloadProtector(AccountMailJobProperties properties) {
    this(properties, new SecureRandom());
  }

  MailPayloadProtector(AccountMailJobProperties properties, SecureRandom secureRandom) {
    try {
      Objects.requireNonNull(properties);
      this.activeKeyId = requireKeyId(properties.activePayloadKeyId());
      this.keys = parseKeys(properties.payloadEncryptionKeys());
      if (!keys.containsKey(activeKeyId)) {
        throw new IllegalArgumentException();
      }
      this.secureRandom = Objects.requireNonNull(secureRandom);
    } catch (RuntimeException exception) {
      throw configurationFailure();
    }
  }

  public ProtectedPayload protect(
    Binding binding,
    String recipient,
    String rawToken,
    Instant recoverableUntil
  ) {
    byte[] plaintext = null;
    try {
      requireBinding(binding);
      requireInstant(recoverableUntil);
      plaintext = encodeSecrets(recipient, rawToken);
      byte[] nonce = new byte[GCM_NONCE_BYTES];
      secureRandom.nextBytes(nonce);

      Cipher cipher = Cipher.getInstance(CIPHER_TRANSFORMATION);
      cipher.init(Cipher.ENCRYPT_MODE, keys.get(activeKeyId), new GCMParameterSpec(GCM_TAG_BITS, nonce));
      cipher.updateAAD(encodeAssociatedData(
        CURRENT_FORMAT_VERSION,
        binding,
        recoverableUntil
      ));
      byte[] ciphertext = cipher.doFinal(plaintext);
      return new ProtectedPayload(
        CURRENT_FORMAT_VERSION,
        activeKeyId,
        nonce,
        ciphertext,
        recoverableUntil
      );
    } catch (GeneralSecurityException | IOException | RuntimeException exception) {
      throw protectionFailure();
    } finally {
      if (plaintext != null) {
        Arrays.fill(plaintext, (byte) 0);
      }
    }
  }

  public RecoveredPayload recover(Binding binding, ProtectedPayload payload) {
    byte[] plaintext = null;
    try {
      requireBinding(binding);
      Objects.requireNonNull(payload);
      if (payload.formatVersion() != CURRENT_FORMAT_VERSION) {
        throw new IllegalArgumentException();
      }
      SecretKey key = keys.get(payload.keyId());
      if (key == null) {
        throw new IllegalArgumentException();
      }

      Cipher cipher = Cipher.getInstance(CIPHER_TRANSFORMATION);
      cipher.init(
        Cipher.DECRYPT_MODE,
        key,
        new GCMParameterSpec(GCM_TAG_BITS, payload.nonce())
      );
      cipher.updateAAD(encodeAssociatedData(
        payload.formatVersion(),
        binding,
        payload.recoverableUntil()
      ));
      plaintext = cipher.doFinal(payload.ciphertext());
      return decodeSecrets(plaintext);
    } catch (GeneralSecurityException | IOException | RuntimeException exception) {
      throw protectionFailure();
    } finally {
      if (plaintext != null) {
        Arrays.fill(plaintext, (byte) 0);
      }
    }
  }

  private static Map<String, SecretKey> parseKeys(String encodedKeyring) {
    if (encodedKeyring == null || encodedKeyring.isBlank()) {
      throw new IllegalArgumentException();
    }
    Map<String, SecretKey> parsed = new LinkedHashMap<>();
    for (String rawEntry : encodedKeyring.split(",", -1)) {
      int separator = rawEntry.indexOf(':');
      if (separator <= 0 || separator == rawEntry.length() - 1) {
        throw new IllegalArgumentException();
      }
      String keyId = requireKeyId(rawEntry.substring(0, separator));
      byte[] keyBytes = null;
      try {
        keyBytes = Base64.getDecoder().decode(rawEntry.substring(separator + 1));
        if (keyBytes.length != AES_256_KEY_BYTES || parsed.containsKey(keyId)) {
          throw new IllegalArgumentException();
        }
        parsed.put(keyId, new SecretKeySpec(keyBytes, "AES"));
      } finally {
        if (keyBytes != null) {
          Arrays.fill(keyBytes, (byte) 0);
        }
      }
    }
    return Map.copyOf(parsed);
  }

  private static byte[] encodeSecrets(String recipient, String rawToken) throws IOException {
    byte[] recipientBytes = null;
    byte[] tokenBytes = null;
    try {
      recipientBytes = requireSecret(recipient, MAX_RECIPIENT_BYTES);
      tokenBytes = requireSecret(rawToken, MAX_TOKEN_BYTES);
      ByteArrayOutputStream output = new ByteArrayOutputStream(
        Integer.BYTES * 2 + recipientBytes.length + tokenBytes.length
      );
      try (DataOutputStream data = new DataOutputStream(output)) {
        writeBytes(data, recipientBytes);
        writeBytes(data, tokenBytes);
      }
      return output.toByteArray();
    } finally {
      if (recipientBytes != null) {
        Arrays.fill(recipientBytes, (byte) 0);
      }
      if (tokenBytes != null) {
        Arrays.fill(tokenBytes, (byte) 0);
      }
    }
  }

  private static RecoveredPayload decodeSecrets(byte[] plaintext) throws IOException {
    try (DataInputStream input = new DataInputStream(new ByteArrayInputStream(plaintext))) {
      byte[] recipient = null;
      byte[] token = null;
      try {
        recipient = readBytes(input, MAX_RECIPIENT_BYTES);
        token = readBytes(input, MAX_TOKEN_BYTES);
        if (input.read() != -1) {
          throw new IOException();
        }
        return new RecoveredPayload(
          new String(recipient, StandardCharsets.UTF_8),
          new String(token, StandardCharsets.UTF_8)
        );
      } finally {
        if (recipient != null) {
          Arrays.fill(recipient, (byte) 0);
        }
        if (token != null) {
          Arrays.fill(token, (byte) 0);
        }
      }
    }
  }

  private static byte[] encodeAssociatedData(
    int formatVersion,
    Binding binding,
    Instant recoverableUntil
  ) throws IOException {
    ByteArrayOutputStream output = new ByteArrayOutputStream();
    try (DataOutputStream data = new DataOutputStream(output)) {
      data.writeInt(formatVersion);
      writeString(data, binding.deliveryId());
      writeString(data, binding.accountId());
      writeString(data, binding.purpose().name());
      writeString(data, binding.tokenReferenceId());
      writeInstant(data, binding.expiresAt());
      writeInstant(data, recoverableUntil);
    }
    return output.toByteArray();
  }

  private static void writeString(DataOutputStream output, String value) throws IOException {
    writeBytes(output, value.getBytes(StandardCharsets.UTF_8));
  }

  private static void writeBytes(DataOutputStream output, byte[] value) throws IOException {
    output.writeInt(value.length);
    output.write(value);
  }

  private static byte[] readBytes(DataInputStream input, int maximumLength) throws IOException {
    int length = input.readInt();
    if (length <= 0 || length > maximumLength) {
      throw new IOException();
    }
    byte[] value = new byte[length];
    input.readFully(value);
    return value;
  }

  private static void writeInstant(DataOutputStream output, Instant value) throws IOException {
    // PostgreSQL persists these job timestamps as TIMESTAMP(3); bind exactly
    // the precision that survives a process restart and database round trip.
    output.writeLong(value.toEpochMilli());
  }

  private static byte[] requireSecret(String value, int maximumLength) {
    if (value == null || value.isBlank()) {
      throw new IllegalArgumentException();
    }
    byte[] encoded = value.getBytes(StandardCharsets.UTF_8);
    if (encoded.length > maximumLength) {
      Arrays.fill(encoded, (byte) 0);
      throw new IllegalArgumentException();
    }
    return encoded;
  }

  private static String requireKeyId(String value) {
    if (value == null || !KEY_ID.matcher(value).matches()) {
      throw new IllegalArgumentException();
    }
    return value;
  }

  private static void requireBinding(Binding binding) {
    Objects.requireNonNull(binding);
  }

  private static void requireInstant(Instant value) {
    Objects.requireNonNull(value);
  }

  private static MailPayloadProtectionException configurationFailure() {
    return new MailPayloadProtectionException(CONFIGURATION_FAILURE_MESSAGE);
  }

  private static MailPayloadProtectionException protectionFailure() {
    return new MailPayloadProtectionException(PROTECTION_FAILURE_MESSAGE);
  }

  public record Binding(
    String deliveryId,
    String accountId,
    MailDeliveryPurpose purpose,
    String tokenReferenceId,
    Instant expiresAt
  ) {
    public Binding {
      if (isBlank(deliveryId)
        || isBlank(accountId)
        || purpose == null
        || isBlank(tokenReferenceId)
        || expiresAt == null) {
        throw protectionFailure();
      }
    }
  }

  public record ProtectedPayload(
    int formatVersion,
    String keyId,
    byte[] nonce,
    byte[] ciphertext,
    Instant recoverableUntil
  ) {
    public ProtectedPayload {
      if (formatVersion <= 0
        || !isKeyId(keyId)
        || nonce == null
        || nonce.length != GCM_NONCE_BYTES
        || ciphertext == null
        || ciphertext.length < GCM_TAG_BITS / Byte.SIZE
        || recoverableUntil == null) {
        throw protectionFailure();
      }
      nonce = nonce.clone();
      ciphertext = ciphertext.clone();
    }

    @Override
    public byte[] nonce() {
      return nonce.clone();
    }

    @Override
    public byte[] ciphertext() {
      return ciphertext.clone();
    }
  }

  public record RecoveredPayload(String recipient, String rawToken) {
    public RecoveredPayload {
      if (isBlank(recipient) || isBlank(rawToken)) {
        throw protectionFailure();
      }
    }

    @Override
    public String toString() {
      return "RecoveredPayload[redacted]";
    }
  }

  public static final class MailPayloadProtectionException extends RuntimeException {
    private MailPayloadProtectionException(String message) {
      super(message);
    }
  }

  private static boolean isBlank(String value) {
    return value == null || value.isBlank();
  }

  private static boolean isKeyId(String value) {
    return value != null && KEY_ID.matcher(value).matches();
  }
}
