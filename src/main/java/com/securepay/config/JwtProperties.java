package com.securepay.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "securepay.jwt")
@Getter @Setter
public class JwtProperties {
    /** Must be at least 32 bytes. Override in production via SECUREPAY_JWT_SECRET. */
    private String secret = "change-me-this-is-a-development-only-secret-key-32b";
    private long accessTokenMinutes = 60;
    private long refreshTokenDays = 7;
}
