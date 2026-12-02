package com.teampulse.identity.config;

import com.teampulse.security.PemKeys;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateCrtKey;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.RSAPublicKeySpec;

public final class JwtKeyMaterial {

  public static final String KEY_ID = "teampulse-1";

  private final RSAPublicKey publicKey;
  private final RSAPrivateKey privateKey;

  private JwtKeyMaterial(RSAPublicKey publicKey, RSAPrivateKey privateKey) {
    this.publicKey = publicKey;
    this.privateKey = privateKey;
  }

  public static JwtKeyMaterial ephemeral() {
    try {
      KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
      generator.initialize(2048);
      KeyPair pair = generator.generateKeyPair();
      return new JwtKeyMaterial((RSAPublicKey) pair.getPublic(), (RSAPrivateKey) pair.getPrivate());
    } catch (GeneralSecurityException ex) {
      throw new IllegalStateException("Could not generate RSA key", ex);
    }
  }

  public static JwtKeyMaterial fromPrivatePem(String pem) {
    RSAPrivateCrtKey privateKey = (RSAPrivateCrtKey) PemKeys.parsePrivateKey(pem);
    try {
      RSAPublicKey publicKey =
          (RSAPublicKey)
              KeyFactory.getInstance("RSA")
                  .generatePublic(
                      new RSAPublicKeySpec(
                          privateKey.getModulus(), privateKey.getPublicExponent()));
      return new JwtKeyMaterial(publicKey, privateKey);
    } catch (GeneralSecurityException ex) {
      throw new IllegalArgumentException("Could not derive public key from private key", ex);
    }
  }

  public RSAPublicKey publicKey() {
    return publicKey;
  }

  public RSAPrivateKey privateKey() {
    return privateKey;
  }
}
