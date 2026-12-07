package com.example.user_service.security;

import com.nimbusds.jose.crypto.RSASSAVerifier;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jwt.SignedJWT;
import org.junit.jupiter.api.Test;

import java.security.KeyPairGenerator;
import java.time.Duration;
import java.util.Base64;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class TokenServiceTest {

    @Test
    void issuesRs256TokenVerifiableWithPublicJwks() throws Exception {
        JwtKeyProvider keys = new JwtKeyProvider("");
        TokenService tokens = new TokenService(keys, "vku-user-service", "vku-smart-scheduler", Duration.ofHours(8));

        TokenService.IssuedToken issued = tokens.issue(42, TokenService.ROLE_STUDENT, Map.of("email", "a@vku.udn.vn"));

        SignedJWT jwt = SignedJWT.parse(issued.token());
        RSAKey publicKey = (RSAKey) keys.publicJwkSet().getKeys().get(0);
        assertThat(publicKey.isPrivate()).isFalse();
        assertThat(jwt.getHeader().getKeyID()).isEqualTo(publicKey.getKeyID());
        assertThat(jwt.verify(new RSASSAVerifier(publicKey))).isTrue();
        assertThat(jwt.getJWTClaimsSet().getSubject()).isEqualTo("42");
        assertThat(jwt.getJWTClaimsSet().getIssuer()).isEqualTo("vku-user-service");
        assertThat(jwt.getJWTClaimsSet().getAudience()).containsExactly("vku-smart-scheduler");
        assertThat(jwt.getJWTClaimsSet().getStringClaim("role")).isEqualTo("STUDENT");
        assertThat(jwt.getJWTClaimsSet().getStringClaim("scope")).isEqualTo("STUDENT");
        assertThat(jwt.getJWTClaimsSet().getStringClaim("email")).isEqualTo("a@vku.udn.vn");
        assertThat(jwt.getJWTClaimsSet().getExpirationTime().toInstant()).isEqualTo(issued.expiresAt().truncatedTo(java.time.temporal.ChronoUnit.SECONDS));
    }

    @Test
    void loadsPkcs8PemFromEnvironment() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        String body = Base64.getMimeEncoder(64, "\n".getBytes()).encodeToString(generator.generateKeyPair().getPrivate().getEncoded());
        String pem = "-----BEGIN PRIVATE KEY-----\n" + body + "\n-----END PRIVATE KEY-----\n";

        RSAKey fromPem = new JwtKeyProvider(pem).signingKey();
        // dạng một dòng với "\n" (như trong file .env) cũng đọc được, cùng key id
        RSAKey fromEscaped = new JwtKeyProvider(pem.replace("\n", "\\n")).signingKey();

        assertThat(fromPem.isPrivate()).isTrue();
        assertThat(fromEscaped.getKeyID()).isEqualTo(fromPem.getKeyID());
    }
}
