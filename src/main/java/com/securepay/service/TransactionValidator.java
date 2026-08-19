package com.securepay.service;

import com.securepay.domain.Account;
import com.securepay.dto.TransactionDtos;
import com.securepay.exception.ApiExceptions;
import com.securepay.repository.TransactionRepository;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

/**
 * Validation stage of the Transaction Service.
 *
 * Runs before any risk scoring: these are hard business invariants, not
 * probabilistic judgements. A transaction failing here is rejected outright
 * rather than scored and reviewed.
 */
@Component
public class TransactionValidator {

    private final TransactionRepository transactionRepository;

    public TransactionValidator(TransactionRepository transactionRepository) {
        this.transactionRepository = transactionRepository;
    }

    public void validate(TransactionDtos.CreateRequest request,
                         Account source,
                         Account dest) {

        if (source.getId().equals(dest.getId())) {
            throw new ApiExceptions.ValidationException(
                "Source and destination accounts must differ");
        }

        if (!source.isActive()) {
            throw new ApiExceptions.AccountInactiveException(
                "Source account is " + source.getStatus());
        }

        if (!dest.isActive()) {
            throw new ApiExceptions.AccountInactiveException(
                "Destination account is " + dest.getStatus());
        }

        if (request.amount().compareTo(BigDecimal.ZERO) <= 0) {
            throw new ApiExceptions.ValidationException("Amount must be positive");
        }

        if (source.getBalance().compareTo(request.amount()) < 0) {
            throw new ApiExceptions.InsufficientFundsException(
                "Insufficient balance for the requested transfer");
        }

        // KYC tier caps
        BigDecimal cap = switch (source.getKycLevel()) {
            case 1 -> new BigDecimal("50000");
            case 2 -> new BigDecimal("200000");
            default -> new BigDecimal("1000000");
        };
        if (request.amount().compareTo(cap) > 0) {
            throw new ApiExceptions.ValidationException(
                "Amount exceeds the limit for KYC level " + source.getKycLevel());
        }

        // Daily aggregate limit
        Instant dayStart = Instant.now().minus(1, ChronoUnit.DAYS);
        BigDecimal spent = transactionRepository.sumRecentBySource(source, dayStart);
        if (spent.add(request.amount()).compareTo(source.getDailyLimit()) > 0) {
            throw new ApiExceptions.ValidationException(
                "Transfer would exceed the account daily limit");
        }

        // Reject clearly future-dated transactions
        if (request.occurredAt() != null
                && request.occurredAt().isAfter(Instant.now().plus(5, ChronoUnit.MINUTES))) {
            throw new ApiExceptions.ValidationException(
                "occurredAt cannot be in the future");
        }
    }
}
