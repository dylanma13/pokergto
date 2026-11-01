package io.nolimit;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.*;
import java.util.*;
import javax.crypto.*;
import javax.crypto.spec.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Opaque browser snapshots. The only persistent server material is one installation key. */
@Component
final class ReplayCodec {
  private final SecureRandom random = new SecureRandom();
  private final SecretKey key;
  private final ObjectMapper mapper;

  static class Expired extends RuntimeException {}

  ReplayCodec(
      ObjectMapper mapper,
      @Value("${nolimit.key-path:data/replay.key}") Path file,
      @Value("${NOLIMIT_REPLAY_KEY:}") String configured)
      throws GeneralSecurityException, IOException {
    this.mapper = mapper;
    byte[] raw;
    if (configured.isBlank()) {
      Path parent = Files.createDirectories(file.toAbsolutePath().getParent());
      if (!Files.exists(file)) {
        byte[] fresh = new byte[32];
        random.nextBytes(fresh);
        Path temp = Files.createTempFile(parent, ".nolimit-", ".key");
        try {
          if (Files.getFileStore(parent).supportsFileAttributeView("posix"))
            Files.setPosixFilePermissions(temp, PosixFilePermissions.fromString("rw-------"));
          Files.write(temp, fresh);
          try {
            Files.move(temp, file);
          } catch (FileAlreadyExistsException concurrentStart) {
            /* use the winning key */
          }
        } finally {
          Files.deleteIfExists(temp);
        }
      }
      raw = Files.readAllBytes(file);
      if (raw.length != 32) throw new IOException("Invalid replay key. Restore the original file.");
    } else {
      if (configured.length() < 32)
        throw new IllegalArgumentException("Use a random replay key of at least 32 characters.");
      raw =
          MessageDigest.getInstance("SHA-256").digest(configured.getBytes(StandardCharsets.UTF_8));
    }
    key = new SecretKeySpec(raw, "AES");
  }

  private Cipher cipher(int mode, byte[] iv, Class<?> type) throws GeneralSecurityException {
    Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
    cipher.init(mode, key, new GCMParameterSpec(128, iv));
    cipher.updateAAD(("nolimit-v4/" + type.getName()).getBytes(StandardCharsets.UTF_8));
    return cipher;
  }

  String seal(Object value) {
    try {
      byte[] iv = new byte[12];
      random.nextBytes(iv);
      var out = new ByteArrayOutputStream();
      out.write(iv);
      out.write(
          cipher(Cipher.ENCRYPT_MODE, iv, value.getClass())
              .doFinal(mapper.writeValueAsBytes(value)));
      return Base64.getUrlEncoder().withoutPadding().encodeToString(out.toByteArray());
    } catch (IOException | GeneralSecurityException e) {
      throw new IllegalStateException(e);
    }
  }

  <T> T open(String token, Class<T> type) {
    if (token == null || token.length() < 40 || token.length() > 131072) throw new Expired();
    try {
      byte[] bytes = Base64.getUrlDecoder().decode(token);
      var cipher = cipher(Cipher.DECRYPT_MODE, Arrays.copyOf(bytes, 12), type);
      return mapper.readValue(cipher.doFinal(bytes, 12, bytes.length - 12), type);
    } catch (IOException | GeneralSecurityException | IllegalArgumentException e) {
      throw new Expired();
    }
  }
}
