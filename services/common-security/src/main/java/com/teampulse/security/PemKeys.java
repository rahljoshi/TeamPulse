package com.teampulse.security;

import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;

public final class PemKeys {

  private PemKeys() {}

  public static RSAPrivateKey parsePrivateKey(String pem) {
    try {
      byte[] der = decode(pem, "PRIVATE KEY");
      return (RSAPrivateKey)
          KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(der));
    } catch (GeneralSecurityException | IllegalArgumentException ex) {
      throw new IllegalArgumentException(
          "IDENTITY_JWT_PRIVATE_KEY_PEM is not a PKCS#8 RSA private key", ex);
    }
  }

  public static RSAPublicKey parsePublicKey(String pem) {
    try {
      byte[] der = decode(pem, "PUBLIC KEY");
      return (RSAPublicKey)
          KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(der));
    } catch (GeneralSecurityException | IllegalArgumentException ex) {
      throw new IllegalArgumentException(
          "teampulse.security.public-key-pem is not an X.509 RSA public key", ex);
    }
  }

  private static byte[] decode(String pem, String kind) {
    String begin = "-----BEGIN " + kind + "-----";
    String end = "-----END " + kind + "-----";
    int start = pem.indexOf(begin);
    int stop = pem.indexOf(end);
    if (start < 0 || stop < 0) {
      throw new IllegalArgumentException("PEM missing " + kind + " markers");
    }
    String body = pem.substring(start + begin.length(), stop).replaceAll("\\s", "");
    return Base64.getDecoder().decode(body);
  }
}
