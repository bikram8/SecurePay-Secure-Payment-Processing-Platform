package com.securepay.security;

import com.securepay.config.JwtProperties;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.Optional;

/**
 * JWT issuance and verification.
 *
 * Access and refresh tokens carry a "type" claim and are validated against
 * the expected type, so a refresh token cannot be replayed as an access
 * token to reach protected endpoints.
 */
@Service
public class JwtService {

    public static final String TYPE_ACCESS = "access";
    public static final String TYPE_REFRESH = "refresh";

    private final SecretKey key;
    private final JwtProperties props;

    public JwtService(JwtProperties props) {
        this.props = props;
        byte[] secret = props.getSecret().getBytes(StandardCharsets.UTF_8);
        if (secret.length < 32) {
            throw new IllegalStateException(
                "securepay.jwt.secret must be at least 32 bytes for HS256");
        }
        this.key = Keys.hmacShaKeyFor(secret);
    }

    public String generateAccessToken(String username, String role) {
        return build(username, role, TYPE_ACCESS, props.getAccessTokenMinutes() * 60_000L);
    }

    public String generateRefreshToken(String username, String role) {
        return build(username, role, TYPE_REFRESH, props.getRefreshTokenDays() * 86_400_000L);
    }

    private String build(String subject, String role, String type, long ttlMillis) {
        Date now = new Date();
        return Jwts.builder()
                .subject(subject)
                .claim("role", role)
                .claim("type", type)
                .issuedAt(now)
                .expiration(new Date(now.getTime() + ttlMillis))
                .signWith(key)
                .compact();
    }

    /** @return claims when the token is valid, signed, unexpired and of the expected type. */
    public Optional<Claims> parse(String token, String expectedType) {
        try {
            Claims claims = Jwts.parser()
                    .verifyWith(key)
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();

            if (!expectedType.equals(claims.get("type", String.class))) {
                return Optional.empty();
            }
            return Optional.of(claims);
        } catch (JwtException | IllegalArgumentException ex) {
            return Optional.empty();
        }
    }

    public long getAccessTokenSeconds() {
        return props.getAccessTokenMinutes() * 60L;
    }
}
