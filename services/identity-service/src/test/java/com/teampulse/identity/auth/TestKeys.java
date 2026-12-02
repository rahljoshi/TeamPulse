package com.teampulse.identity.auth;

import com.teampulse.identity.config.JwtKeyMaterial;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.util.Base64;

final class TestKeys {

  private TestKeys() {}

  static JwtKeyMaterial generate() {
    try {
      KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
      generator.initialize(2048);
      KeyPair pair = generator.generateKeyPair();
      String pem =
          "-----BEGIN PRIVATE KEY-----\n"
              + Base64.getMimeEncoder(64, new byte[] {'\n'})
                  .encodeToString(pair.getPrivate().getEncoded())
              + "\n-----END PRIVATE KEY-----\n";
      return JwtKeyMaterial.fromPrivatePem(pem);
    } catch (Exception ex) {
      throw new IllegalStateException(ex);
    }
  }
}
