package com.intavern.security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.HexFormat;
import org.bouncycastle.crypto.generators.SCrypt;
import org.springframework.stereotype.Component;

@Component
public class PasswordHasher {

  private static final int SCRYPT_N = 16_384;
  private static final int SCRYPT_R = 8;
  private static final int SCRYPT_P = 1;
  private static final int KEY_LENGTH = 64;
  private static final SecureRandom RANDOM = new SecureRandom();

  public boolean matches(String rawPassword, String storedHash) {
    String[] parts = storedHash == null ? new String[0] : storedHash.split("\\$");
    if (parts.length != 3 || !"scrypt".equals(parts[0])) {
      return false;
    }

    byte[] salt = parts[1].getBytes(StandardCharsets.UTF_8);
    byte[] expectedDigest = HexFormat.of().parseHex(parts[2]);
    byte[] actualDigest = scrypt(rawPassword, salt);
    return MessageDigest.isEqual(actualDigest, expectedDigest);
  }

  public String hash(String rawPassword) {
    String salt = HexFormat.of().formatHex(saltBytes());
    byte[] digest = scrypt(rawPassword, salt.getBytes(StandardCharsets.UTF_8));
    return "scrypt$" + salt + "$" + HexFormat.of().formatHex(digest);
  }

  private byte[] scrypt(String rawPassword, byte[] salt) {
    return SCrypt.generate(
      rawPassword.getBytes(StandardCharsets.UTF_8),
      salt,
      SCRYPT_N,
      SCRYPT_R,
      SCRYPT_P,
      KEY_LENGTH
    );
  }

  private byte[] saltBytes() {
    byte[] salt = new byte[16];
    RANDOM.nextBytes(salt);
    return salt;
  }
}
