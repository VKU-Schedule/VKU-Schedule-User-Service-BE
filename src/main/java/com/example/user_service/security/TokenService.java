package com.example.user_service.security;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.Map;
import java.util.UUID;

/**
 * Phát access token (JWT RS256) sau khi đăng nhập. API Gateway kiểm chữ ký qua JWKS,
 * issuer, audience, hạn dùng và claim {@code role}, rồi gửi {@code X-User-Id} / {@code X-User-Role} xuống service.
 * Claim {@code scope} (= role) dành cho JWT authorizer của AWS API Gateway (xem {@link OpenIdConfigurationController}).
 */
@Service
public class TokenService {

    public static final String ROLE_STUDENT = "STUDENT";
    public static final String ROLE_ADMIN = "ADMIN";

    private final JwtKeyProvider keys;
    private final String issuer;
    private final String audience;
    private final Duration ttl;

    public TokenService(JwtKeyProvider keys,
                        @Value("${JWT_ISSUER:vku-user-service}") String issuer,
                        @Value("${JWT_AUDIENCE:vku-smart-scheduler}") String audience,
                        @Value("${JWT_TTL:PT8H}") Duration ttl) {
        this.keys = keys;
        this.issuer = issuer;
        this.audience = audience;
        this.ttl = ttl;
    }

    public IssuedToken issue(long subjectId, String role, Map<String, Object> extraClaims) {
        Instant now = Instant.now();
        Instant expiresAt = now.plus(ttl);
        JWTClaimsSet.Builder claims = new JWTClaimsSet.Builder()
                .issuer(issuer)
                .audience(audience)
                .subject(Long.toString(subjectId))
                .issueTime(Date.from(now))
                .notBeforeTime(Date.from(now))
                .expirationTime(Date.from(expiresAt))
                .jwtID(UUID.randomUUID().toString())
                .claim("role", role)
                // AWS API Gateway (JWT authorizer) so authorization_scopes của route với claim "scope".
                // Spring gateway local bỏ qua claim này, chỉ đọc "role".
                .claim("scope", role);
        extraClaims.forEach(claims::claim);

        SignedJWT jwt = new SignedJWT(
                new JWSHeader.Builder(JWSAlgorithm.RS256)
                        .keyID(keys.signingKey().getKeyID())
                        .type(JOSEObjectType.JWT)
                        .build(),
                claims.build());
        try {
            jwt.sign(new RSASSASigner(keys.signingKey()));
        } catch (JOSEException e) {
            throw new IllegalStateException("Không ký được JWT", e);
        }
        return new IssuedToken(jwt.serialize(), expiresAt);
    }

    public record IssuedToken(String token, Instant expiresAt) {
    }
}
