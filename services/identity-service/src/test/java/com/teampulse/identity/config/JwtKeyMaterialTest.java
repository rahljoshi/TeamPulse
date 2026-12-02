package com.teampulse.identity.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.util.Base64;
import org.junit.jupiter.api.Test;

class JwtKeyMaterialTest {

  @Test
  void rejectsStartupWithoutAConfiguredKey() {
    assertThatThrownBy(() -> JwtKeyMaterial.loadConfigured(" ", ""))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("IDENTITY_JWT_PRIVATE_KEY_PEM");
  }

  @Test
  void loadsTheConfiguredPem() throws Exception {
    String pem = pem();

    JwtKeyMaterial keys = JwtKeyMaterial.loadConfigured(pem, "");

    assertThat(keys.privateKey().getEncoded()).isNotEmpty();
  }

  @Test
  void inlinePemWinsOverALocation() throws Exception {
    String pem = pem();

    JwtKeyMaterial keys = JwtKeyMaterial.loadConfigured(pem, "not-a-key");

    assertThat(keys.publicKey()).isNotNull();
  }

  private static String pem() throws Exception {
    KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
    generator.initialize(2048);
    KeyPair pair = generator.generateKeyPair();
    return "-----BEGIN PRIVATE KEY-----\n"
        + Base64.getMimeEncoder(64, new byte[] {'\n'})
            .encodeToString(pair.getPrivate().getEncoded())
        + "\n-----END PRIVATE KEY-----\n";
  }
}
