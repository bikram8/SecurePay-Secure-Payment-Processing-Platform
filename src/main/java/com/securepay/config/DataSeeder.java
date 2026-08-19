package com.securepay.config;

import com.securepay.domain.Account;
import com.securepay.domain.User;
import com.securepay.domain.enums.Role;
import com.securepay.dto.TransactionDtos;
import com.securepay.domain.enums.Channel;
import com.securepay.repository.AccountRepository;
import com.securepay.repository.UserRepository;
import com.securepay.service.TransactionService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Seeds demo data on startup so the application is immediately explorable.
 * Disabled in tests and controllable via securepay.seed.enabled.
 */
@Configuration
@ConditionalOnProperty(name = "securepay.seed.enabled", havingValue = "true", matchIfMissing = true)
public class DataSeeder {

    private static final Logger log = LoggerFactory.getLogger(DataSeeder.class);

    private static final String[] NAMES = {
        "Aarav Sharma", "Diya Patel", "Rohan Reddy", "Priya Nair", "Kabir Iyer",
        "Ananya Das", "Vikram Mehta", "Meera Singh", "Arjun Verma", "Sneha Bose",
        "Rahul Kulkarni", "Ishita Chopra", "Karan Malhotra", "Nisha Rao"
    };

    @Bean
    ApplicationRunner seed(UserRepository userRepository,
                           AccountRepository accountRepository,
                           PasswordEncoder passwordEncoder,
                           TransactionService transactionService) {
        return args -> {
            if (userRepository.count() > 0) {
                log.info("Seed data already present, skipping");
                return;
            }

            createUser(userRepository, passwordEncoder, "admin",
                       "admin@securepay.io", "Admin@12345", Role.ADMIN);
            createUser(userRepository, passwordEncoder, "investigator",
                       "inv@securepay.io", "Invest@12345", Role.INVESTIGATOR);
            createUser(userRepository, passwordEncoder, "analyst",
                       "analyst@securepay.io", "Analyst@12345", Role.ANALYST);
            log.info("Seeded 3 users");

            Random rng = new Random(42);
            List<Account> established = new ArrayList<>();

            // Long-standing, well-funded accounts
            for (int i = 0; i < 12; i++) {
                established.add(accountRepository.save(Account.builder()
                        .accountNumber(String.format("AC%06d", 100000 + i))
                        .holderName(NAMES[i % NAMES.length])
                        .openedAt(LocalDate.now().minusDays(400 + rng.nextInt(1800)))
                        .kycLevel(3)
                        .balance(new BigDecimal("2500000.00"))
                        .dailyLimit(new BigDecimal("1000000.00"))
                        .build()));
            }

            // Freshly opened, low-KYC accounts — the mule-like profile
            List<Account> fresh = new ArrayList<>();
            for (int i = 0; i < 4; i++) {
                fresh.add(accountRepository.save(Account.builder()
                        .accountNumber(String.format("MU%06d", 900000 + i))
                        .holderName(NAMES[(i + 8) % NAMES.length])
                        .openedAt(LocalDate.now().minusDays(3 + rng.nextInt(20)))
                        .kycLevel(1)
                        .balance(new BigDecimal("300000.00"))
                        .dailyLimit(new BigDecimal("200000.00"))
                        .build()));
            }
            log.info("Seeded {} accounts", established.size() + fresh.size());

            int allowed = 0, flagged = 0;

            // Routine low-risk traffic between established accounts
            for (int i = 0; i < 40; i++) {
                Account src = established.get(rng.nextInt(established.size()));
                Account dst = established.get(rng.nextInt(established.size()));
                if (src.getId().equals(dst.getId())) continue;

                try {
                    var txn = transactionService.process(new TransactionDtos.CreateRequest(
                            String.format("TXN%06d", i + 1),
                            src.getAccountNumber(), dst.getAccountNumber(),
                            BigDecimal.valueOf(500 + rng.nextInt(8000)),
                            Channel.UPI, "dev-trusted-" + i, 85.0 + rng.nextInt(14),
                            (double) rng.nextInt(20),
                            Instant.now().minus(rng.nextInt(240), ChronoUnit.HOURS)));
                    if (txn.getStatus().name().equals("APPROVED")) allowed++;
                } catch (RuntimeException ex) {
                    log.debug("Seed txn skipped: {}", ex.getMessage());
                }
            }

            // Suspicious traffic: fresh low-KYC accounts, untrusted devices, far away, at night
            for (int i = 0; i < 8; i++) {
                Account src = fresh.get(i % fresh.size());
                Account dst = established.get(rng.nextInt(established.size()));
                try {
                    transactionService.process(new TransactionDtos.CreateRequest(
                            String.format("TXN-SUSPECT-%03d", i + 1),
                            src.getAccountNumber(), dst.getAccountNumber(),
                            BigDecimal.valueOf(42000 + rng.nextInt(6000)),
                            Channel.IMPS, "dev-unknown-" + i, 6.0 + rng.nextInt(10),
                            900.0 + rng.nextInt(1200),
                            Instant.now().minus(rng.nextInt(72), ChronoUnit.HOURS)
                                   .truncatedTo(ChronoUnit.DAYS).plus(3, ChronoUnit.HOURS)));
                    flagged++;
                } catch (RuntimeException ex) {
                    log.debug("Seed suspect txn skipped: {}", ex.getMessage());
                }
            }

            log.info("Seeded transactions: {} approved, {} suspicious submitted", allowed, flagged);
            log.info("Credentials -> admin/Admin@12345  investigator/Invest@12345  analyst/Analyst@12345");
        };
    }

    private void createUser(UserRepository repo, PasswordEncoder encoder,
                            String username, String email, String password, Role role) {
        repo.save(User.builder()
                .username(username)
                .email(email)
                .passwordHash(encoder.encode(password))
                .role(role)
                .enabled(true)
                .build());
    }
}
