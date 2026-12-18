package com.smartdistribution.shared.security.jwt;

import com.smartdistribution.shared.security.config.SecurityProperties;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.JwtParser;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.time.Clock;
import java.time.Instant;
import java.util.Date;

@Component
public class JwtProvider {

    private final SecurityProperties properties;
    private final SecretKey signingKey;
    private final JwtParser jwtParser;
    private final Clock clock;

    /**
     * @param properties JWT 的簽章金鑰、簽發者與有效期間
     * @param clock      簽發與驗證到期都用同一個時鐘，測試換成固定起點的時鐘時兩邊仍一致
     */
    public JwtProvider(SecurityProperties properties, Clock clock) {
        this.properties = properties;
        this.clock = clock;
        this.signingKey = createSigningKey(properties.jwt().secret());
        this.jwtParser = Jwts.parser()
                .verifyWith(signingKey)
                .requireIssuer(properties.jwt().issuer())
                //JJWT 預設讀系統時間判斷是否過期，改成和簽發相同的時鐘
                .clock(() -> Date.from(clock.instant()))
                .build();
    }

    public String generateAccessToken(Long userId) {
        Instant issuedAt = Instant.now(clock);
        Instant expiresAt = issuedAt.plus(properties.jwt().accessTokenExpiration());

        return Jwts.builder()
                .issuer(properties.jwt().issuer())
                .subject(userId.toString())
                .issuedAt(Date.from(issuedAt))
                .expiration(Date.from(expiresAt))
                .signWith(signingKey)
                .compact();
    }

    public Long getUserId(String token) {
        String subject = jwtParser.parseSignedClaims(token)
                .getPayload()
                .getSubject();

        return Long.valueOf(subject);
    }

    private SecretKey createSigningKey(String secret) {
        try {
            byte[] keyBytes = Decoders.BASE64.decode(secret);
            SecretKey secretKey = Keys.hmacShaKeyFor(keyBytes);
            return secretKey;
        } catch (JwtException | IllegalArgumentException exception) {
            throw new IllegalStateException(
                    "JWT secret must be a Base64-encoded key of at least 256 bits",
                    exception
            );
        }
    }
}
