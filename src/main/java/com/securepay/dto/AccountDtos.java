package com.securepay.dto;

import com.securepay.domain.enums.AccountStatus;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.LocalDate;

public class AccountDtos {

    public record CreateRequest(
            @NotBlank @Size(min = 4, max = 32) String accountNumber,
            @NotBlank @Size(min = 2, max = 128) String holderName,
            @NotNull @PastOrPresent LocalDate openedAt,
            @Min(1) @Max(3) int kycLevel,
            @DecimalMin("0.00") BigDecimal initialBalance,
            @DecimalMin("0.00") BigDecimal dailyLimit) {}

    public record AccountResponse(
            String id,
            String accountNumber,
            String holderName,
            BigDecimal balance,
            LocalDate openedAt,
            int kycLevel,
            AccountStatus status,
            BigDecimal dailyLimit,
            long ageInDays) {}
}
