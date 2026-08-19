package com.securepay.service;

import com.securepay.domain.Account;
import com.securepay.domain.User;
import com.securepay.domain.enums.Channel;
import com.securepay.domain.enums.Role;
import com.securepay.domain.enums.TransactionStatus;
import com.securepay.dto.TransactionDtos;
import com.securepay.repository.AccountRepository;
import com.securepay.repository.AuditLogRepository;
import com.securepay.repository.TransactionRepository;
import com.securepay.repository.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Concurrency safety.
 *
 * Deliberately NOT @Transactional: these tests need real committed state
 * across several threads, which a rollback-per-test wrapper would hide.
 * Fixtures are therefore cleaned up explicitly.
 */
@SpringBootTest
@ActiveProfiles(resolver = com.securepay.TestProfileResolver.class)
@DisplayName("Concurrency — no lost updates or double spends")
class ConcurrencyIT {

    @Autowired TransactionService transactionService;
    @Autowired AccountRepository accountRepository;
    @Autowired TransactionRepository transactionRepository;
    @Autowired UserRepository userRepository;
    @Autowired AuditLogRepository auditLogRepository;
    @Autowired PasswordEncoder passwordEncoder;

    private Account payer;
    private Account payee;

    @BeforeEach
    void setUp() {
        transactionRepository.deleteAll();
        accountRepository.deleteAll();
        auditLogRepository.deleteAll();

        if (!userRepository.existsByUsername("conc-admin")) {
            userRepository.save(User.builder()
                    .username("conc-admin").email("conc@test.io")
                    .passwordHash(passwordEncoder.encode("Password123"))
                    .role(Role.ADMIN).enabled(true).build());
        }

        payer = accountRepository.save(Account.builder()
                .accountNumber("CONC-PAYER").holderName("Payer")
                .openedAt(LocalDate.now().minusDays(900)).kycLevel(3)
                .balance(new BigDecimal("10000.00"))
                .dailyLimit(new BigDecimal("1000000.00")).build());

        payee = accountRepository.save(Account.builder()
                .accountNumber("CONC-PAYEE").holderName("Payee")
                .openedAt(LocalDate.now().minusDays(800)).kycLevel(3)
                .balance(new BigDecimal("0.00"))
                .dailyLimit(new BigDecimal("1000000.00")).build());
    }

    @AfterEach
    void tearDown() {
        // This class commits real state, so it must clean up after itself or
        // it pollutes every test that runs later in the same JVM.
        transactionRepository.deleteAll();
        accountRepository.deleteAll();
        auditLogRepository.deleteAll();
    }

    @Test
    @DisplayName("concurrent debits never overdraw the account")
    void concurrentDebitsDoNotOverdraw() throws Exception {
        int threads = 10;
        BigDecimal each = new BigDecimal("2000.00");   // 10 x 2000 = 20000 > 10000 balance

        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch startGate = new CountDownLatch(1);
        AtomicInteger succeeded = new AtomicInteger();
        AtomicInteger rejected = new AtomicInteger();

        for (int i = 0; i < threads; i++) {
            final int n = i;
            pool.submit(() -> {
                try {
                    startGate.await();
                    transactionService.process(new TransactionDtos.CreateRequest(
                            "CONC-" + n, payer.getAccountNumber(), payee.getAccountNumber(),
                            each, Channel.UPI, "dev", 95.0, 1.0, null));
                    succeeded.incrementAndGet();
                } catch (Exception ex) {
                    rejected.incrementAndGet();
                }
                return null;
            });
        }

        startGate.countDown();                 // release all threads simultaneously
        pool.shutdown();
        assertThat(pool.awaitTermination(60, TimeUnit.SECONDS)).isTrue();

        BigDecimal finalBalance = accountRepository
                .findByAccountNumber("CONC-PAYER").orElseThrow().getBalance();

        // The invariant that actually matters
        assertThat(finalBalance).isGreaterThanOrEqualTo(BigDecimal.ZERO);
        assertThat(succeeded.get() + rejected.get()).isEqualTo(threads);

        // Debits actually applied must reconcile exactly with the balance drop
        long approved = transactionRepository.findAll().stream()
                .filter(t -> t.getStatus() == TransactionStatus.APPROVED).count();
        BigDecimal expected = new BigDecimal("10000.00")
                .subtract(each.multiply(BigDecimal.valueOf(approved)));
        assertThat(finalBalance).isEqualByComparingTo(expected);
    }

    @Test
    @DisplayName("the same reference submitted concurrently settles only once")
    void concurrentDuplicateReferenceSettlesOnce() throws Exception {
        int threads = 8;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch startGate = new CountDownLatch(1);

        for (int i = 0; i < threads; i++) {
            pool.submit(() -> {
                try {
                    startGate.await();
                    transactionService.process(new TransactionDtos.CreateRequest(
                            "CONC-IDEM", payer.getAccountNumber(), payee.getAccountNumber(),
                            new BigDecimal("1000.00"), Channel.UPI, "dev", 95.0, 1.0, null));
                } catch (Exception ignored) {
                    // Losers of the race fail on the unique constraint — expected
                }
                return null;
            });
        }

        startGate.countDown();
        pool.shutdown();
        assertThat(pool.awaitTermination(60, TimeUnit.SECONDS)).isTrue();

        // Exactly one row, and exactly one debit
        List<?> stored = transactionRepository.findAll();
        assertThat(stored).hasSize(1);

        BigDecimal balance = accountRepository
                .findByAccountNumber("CONC-PAYER").orElseThrow().getBalance();
        assertThat(balance).isEqualByComparingTo("9000.00");
    }
}
