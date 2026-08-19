package com.securepay.controller;

import com.securepay.dto.AccountDtos;
import com.securepay.service.AccountService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/accounts")
@Tag(name = "Accounts", description = "Account provisioning and lookup")
public class AccountController {

    private final AccountService accountService;

    public AccountController(AccountService accountService) {
        this.accountService = accountService;
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('ADMIN','INVESTIGATOR')")
    @Operation(summary = "Open a new account")
    public ResponseEntity<AccountDtos.AccountResponse> create(
            @Valid @RequestBody AccountDtos.CreateRequest request) {
        var account = accountService.create(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(AccountService.toDto(account));
    }

    @GetMapping
    @Operation(summary = "List accounts")
    public Page<AccountDtos.AccountResponse> list(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return accountService.findAll(PageRequest.of(page, Math.min(size, 200)))
                .map(AccountService::toDto);
    }

    @GetMapping("/{accountNumber}")
    @Operation(summary = "Fetch one account by its number")
    public AccountDtos.AccountResponse get(@PathVariable String accountNumber) {
        return AccountService.toDto(accountService.findByNumber(accountNumber));
    }
}
