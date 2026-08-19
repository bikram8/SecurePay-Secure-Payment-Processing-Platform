package com.securepay.service;

import com.securepay.domain.Account;
import com.securepay.dto.AccountDtos;
import com.securepay.exception.ApiExceptions;
import com.securepay.repository.AccountRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

@Service
public class AccountService {

    private final AccountRepository accountRepository;
    private final AuditService auditService;

    public AccountService(AccountRepository accountRepository, AuditService auditService) {
        this.accountRepository = accountRepository;
        this.auditService = auditService;
    }

    @Transactional
    public Account create(AccountDtos.CreateRequest request) {
        if (accountRepository.existsByAccountNumber(request.accountNumber())) {
            throw new ApiExceptions.ConflictException("Account number already exists");
        }

        Account account = accountRepository.save(Account.builder()
                .accountNumber(request.accountNumber())
                .holderName(request.holderName())
                .openedAt(request.openedAt())
                .kycLevel(request.kycLevel())
                .balance(request.initialBalance() == null
                        ? BigDecimal.ZERO : request.initialBalance())
                .dailyLimit(request.dailyLimit() == null
                        ? new BigDecimal("200000.00") : request.dailyLimit())
                .build());

        auditService.record("ACCOUNT_CREATED", "account", account.getId().toString(),
                "number=" + account.getAccountNumber());
        return account;
    }

    @Transactional(readOnly = true)
    public Account findByNumber(String accountNumber) {
        return accountRepository.findByAccountNumber(accountNumber)
                .orElseThrow(() -> new ApiExceptions.NotFoundException(
                        "Account not found: " + accountNumber));
    }

    @Transactional(readOnly = true)
    public Page<Account> findAll(Pageable pageable) {
        return accountRepository.findAll(pageable);
    }

    public static AccountDtos.AccountResponse toDto(Account a) {
        return new AccountDtos.AccountResponse(
                a.getId().toString(),
                a.getAccountNumber(),
                a.getHolderName(),
                a.getBalance(),
                a.getOpenedAt(),
                a.getKycLevel(),
                a.getStatus(),
                a.getDailyLimit(),
                a.getAgeInDays());
    }
}
