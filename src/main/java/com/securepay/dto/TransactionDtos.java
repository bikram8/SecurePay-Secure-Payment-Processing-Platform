package com.securepay.dto;

import com.securepay.domain.enums.Channel;
import com.securepay.domain.enums.Decision;
import com.securepay.domain.enums.RiskLevel;
import com.securepay.domain.enums.TransactionStatus;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public class TransactionDtos {

    public record CreateRequest(
            @NotBlank @Size(min = 4, max = 64) String reference,
            @NotBlank String sourceAccountNumber,
            @NotBlank String destAccountNumber,
            @NotNull @DecimalMin(value = "0.01", message = "amount must be positive")
            @Digits(integer = 16, fraction = 2) BigDecimal amount,
            @NotNull Channel channel,
            String deviceId,
            @DecimalMin("0.0") @DecimalMax("100.0") Double deviceTrustScore,
            @DecimalMin("0.0") Double geoDistanceKm,
            Instant occurredAt) {

        public double trustOrDefault() {
            return deviceTrustScore == null ? 50.0 : deviceTrustScore;
        }

        public double geoOrDefault() {
            return geoDistanceKm == null ? 0.0 : geoDistanceKm;
        }
    }

    public record AssessmentResponse(
            double ruleScore,
            double anomalyScore,
            double velocityScore,
            double finalScore,
            RiskLevel riskLevel,
            Decision decision,
            List<String> triggeredRules,
            String explanation,
            long evaluationMs) {}

    public record TransactionResponse(
            String id,
            String reference,
            String sourceAccountNumber,
            String destAccountNumber,
            BigDecimal amount,
            String currency,
            Channel channel,
            TransactionStatus status,
            Instant occurredAt,
            AssessmentResponse assessment) {}

    /** Score a hypothetical transaction without persisting it. */
    public record SimulateRequest(
            @NotNull @DecimalMin("0.01") BigDecimal amount,
            @NotBlank String sourceAccountNumber,
            @NotBlank String destAccountNumber,
            @NotNull Channel channel,
            @DecimalMin("0.0") @DecimalMax("100.0") Double deviceTrustScore,
            @DecimalMin("0.0") Double geoDistanceKm,
            Instant occurredAt) {}
}
