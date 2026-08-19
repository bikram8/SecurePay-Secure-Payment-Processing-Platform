package com.securepay.dto;

import jakarta.validation.constraints.*;

import java.time.Instant;

public class RuleDtos {

    public record RuleResponse(
            String id,
            String code,
            String description,
            String ruleType,
            double threshold,
            Double secondaryThreshold,
            double weight,
            boolean active,
            Instant updatedAt) {}

    public record CreateRequest(
            @NotBlank @Size(max = 48) String code,
            @NotBlank @Size(max = 255) String description,
            @NotBlank String ruleType,
            double threshold,
            Double secondaryThreshold,
            @DecimalMin("0.0") @DecimalMax("100.0") double weight) {}

    public record UpdateRequest(
            @DecimalMin("0.0") @DecimalMax("100.0") Double weight,
            Boolean active,
            Double threshold,
            Double secondaryThreshold,
            String description) {}
}
