package com.teampulse.identity.auth;

import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.KeyUse;
import com.nimbusds.jose.jwk.RSAKey;
import com.teampulse.identity.config.JwtKeyMaterial;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class JwksController {

  private final JwtKeyMaterial keys;

  public JwksController(JwtKeyMaterial keys) {
    this.keys = keys;
  }

  @GetMapping("/.well-known/jwks.json")
  public Map<String, Object> jwks() {
    RSAKey jwk =
        new RSAKey.Builder(keys.publicKey())
            .keyID(JwtKeyMaterial.KEY_ID)
            .keyUse(KeyUse.SIGNATURE)
            .build();
    return new JWKSet(jwk.toPublicJWK()).toJSONObject();
  }
}
