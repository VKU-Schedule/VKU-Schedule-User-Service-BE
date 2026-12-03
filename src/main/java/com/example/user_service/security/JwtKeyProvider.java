package com.example.user_service.security;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.KeyUse;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.security.KeyFactory;
import java.security.interfaces.RSAPrivateCrtKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.RSAPublicKeySpec;
import java.util.Base64;

/**
 * Khoá RSA ký JWT (RS256).
 * <p>
 * {@code JWT_PRIVATE_KEY} = private key PKCS#8 dạng PEM ({@code openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048}).
 * Không đặt thì tự sinh khoá mới mỗi lần khởi động: token cũ hết hiệu lực sau khi User Service restart
 * (chỉ nên dùng khi chạy dev).
 */
@Component
@Slf4j
public class JwtKeyProvider {

    private final RSAKey rsaKey;

    public JwtKeyProvider(@Value("${JWT_PRIVATE_KEY:}") String privateKeyPem) {
        this.rsaKey = privateKeyPem == null || privateKeyPem.isBlank() ? generate() : fromPem(privateKeyPem);
    }

    public RSAKey signingKey() {
        return rsaKey;
    }

    /** JWKS công khai (chỉ public key) cho API Gateway kiểm token. */
    public JWKSet publicJwkSet() {
        return new JWKSet(rsaKey.toPublicJWK());
    }

    private static RSAKey generate() {
        log.warn("JWT_PRIVATE_KEY chưa đặt: sinh khoá RSA tạm, token sẽ hết hiệu lực khi User Service restart");
        try {
            return new RSAKeyGenerator(2048).keyUse(KeyUse.SIGNATURE).keyIDFromThumbprint(true).generate();
        } catch (JOSEException e) {
            throw new IllegalStateException("Không sinh được khoá RSA", e);
        }
    }

    static RSAKey fromPem(String pem) {
        try {
            String body = pem.replace("\\n", "\n")
                    .replaceAll("-----(BEGIN|END) PRIVATE KEY-----", "")
                    .replaceAll("\\s", "");
            KeyFactory factory = KeyFactory.getInstance("RSA");
            RSAPrivateCrtKey privateKey = (RSAPrivateCrtKey) factory.generatePrivate(
                    new PKCS8EncodedKeySpec(Base64.getDecoder().decode(body)));
            RSAPublicKey publicKey = (RSAPublicKey) factory.generatePublic(
                    new RSAPublicKeySpec(privateKey.getModulus(), privateKey.getPublicExponent()));
            RSAKey key = new RSAKey.Builder(publicKey).privateKey(privateKey).keyUse(KeyUse.SIGNATURE).build();
            return new RSAKey.Builder(key).keyID(key.computeThumbprint().toString()).build();
        } catch (Exception e) {
            throw new IllegalStateException("JWT_PRIVATE_KEY không phải private key RSA PKCS#8 (PEM) hợp lệ", e);
        }
    }
}
