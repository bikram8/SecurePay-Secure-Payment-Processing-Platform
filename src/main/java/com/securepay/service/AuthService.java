package com.securepay.service;

import com.securepay.domain.User;
import com.securepay.dto.AuthDtos;
import com.securepay.exception.ApiExceptions;
import com.securepay.repository.UserRepository;
import com.securepay.security.JwtService;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

/** Authentication and Authorization service. */
@Service
public class AuthService {

    private static final int MAX_FAILED_ATTEMPTS = 5;
    private static final int LOCKOUT_MINUTES = 15;

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final AuditService auditService;

    public AuthService(UserRepository userRepository,
                       PasswordEncoder passwordEncoder,
                       JwtService jwtService,
                       AuditService auditService) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.auditService = auditService;
    }

    @Transactional
    public AuthDtos.TokenResponse login(AuthDtos.LoginRequest request) {
        User user = userRepository.findByUsername(request.username())
                .orElseThrow(() -> {
                    auditService.record("system", "LOGIN_FAILED", "user",
                            null, "unknown username", null);
                    // Same exception as a wrong password: no user enumeration
                    return new BadCredentialsException("Invalid credentials");
                });

        if (user.isLocked()) {
            throw new ApiExceptions.ValidationException(
                    "Account temporarily locked due to repeated failed attempts");
        }

        if (!user.isEnabled()) {
            throw new ApiExceptions.ValidationException("Account is disabled");
        }

        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            registerFailure(user);
            throw new BadCredentialsException("Invalid credentials");
        }

        // Success resets the counter
        user.setFailedLoginAttempts(0);
        user.setLockedUntil(null);
        userRepository.save(user);

        auditService.record(user.getUsername(), "LOGIN_SUCCESS", "user",
                user.getId().toString(), null, null);

        return buildTokens(user);
    }

    private void registerFailure(User user) {
        int attempts = user.getFailedLoginAttempts() + 1;
        user.setFailedLoginAttempts(attempts);
        if (attempts >= MAX_FAILED_ATTEMPTS) {
            user.setLockedUntil(Instant.now().plus(LOCKOUT_MINUTES, ChronoUnit.MINUTES));
        }
        userRepository.save(user);
        auditService.record(user.getUsername(), "LOGIN_FAILED", "user",
                user.getId().toString(), "attempt " + attempts, null);
    }

    @Transactional(readOnly = true)
    public AuthDtos.TokenResponse refresh(String refreshToken) {
        var claims = jwtService.parse(refreshToken, JwtService.TYPE_REFRESH)
                .orElseThrow(() -> new BadCredentialsException("Invalid refresh token"));

        User user = userRepository.findByUsername(claims.getSubject())
                .orElseThrow(() -> new BadCredentialsException("Invalid refresh token"));

        if (!user.isEnabled()) {
            throw new ApiExceptions.ValidationException("Account is disabled");
        }
        return buildTokens(user);
    }

    @Transactional
    public User register(AuthDtos.RegisterRequest request) {
        if (userRepository.existsByUsername(request.username())) {
            throw new ApiExceptions.ConflictException("Username already exists");
        }
        if (userRepository.existsByEmail(request.email())) {
            throw new ApiExceptions.ConflictException("Email already registered");
        }

        User user = userRepository.save(User.builder()
                .username(request.username())
                .email(request.email())
                .passwordHash(passwordEncoder.encode(request.password()))
                .role(request.role())
                .enabled(true)
                .build());

        auditService.record("USER_CREATED", "user", user.getId().toString(),
                "role=" + user.getRole());
        return user;
    }

    @Transactional(readOnly = true)
    public User findByUsername(String username) {
        return userRepository.findByUsername(username)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("User not found"));
    }

    private AuthDtos.TokenResponse buildTokens(User user) {
        String role = user.getRole().name();
        return new AuthDtos.TokenResponse(
                jwtService.generateAccessToken(user.getUsername(), role),
                jwtService.generateRefreshToken(user.getUsername(), role),
                "Bearer",
                jwtService.getAccessTokenSeconds(),
                toDto(user));
    }

    public static AuthDtos.UserResponse toDto(User user) {
        return new AuthDtos.UserResponse(
                user.getId().toString(),
                user.getUsername(),
                user.getEmail(),
                user.getRole(),
                user.isEnabled());
    }
}
