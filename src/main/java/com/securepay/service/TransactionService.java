package com.securepay.service;

import com.securepay.domain.*;
import com.securepay.domain.enums.*;
import com.securepay.dto.TransactionDtos;
import com.securepay.exception.ApiExceptions;
import com.securepay.repository.*;
import com.securepay.service.fraud.DecisionEngine;
import com.securepay.service.fraud.RiskContext;
import com.securepay.service.fraud.RiskEngine;
import com.securepay.service.fraud.ScoringResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

/**
 * Transaction Service — the orchestrator in the architecture.
 *
 * Pipeline: idempotency check -> validation -> risk scoring -> decision ->
 * settlement -> persistence -> audit/alerts.
 *
 * The whole flow is one database transaction, so a failure anywhere leaves
 * no partially-applied balance change.
 */
@Service
public class TransactionService {

    private static final Logger log = LoggerFactory.getLogger(TransactionService.class);

    private final TransactionRepository transactionRepository;
    private final AccountRepository accountRepository;
    private final RiskAssessmentRepository assessmentRepository;
    private final TransactionValidator validator;
    private final RiskEngine riskEngine;
    private final DecisionEngine decisionEngine;
    private final CaseService caseService;
    private final AuditService auditService;

    public TransactionService(TransactionRepository transactionRepository,
                              AccountRepository accountRepository,
                              RiskAssessmentRepository assessmentRepository,
                              TransactionValidator validator,
                              RiskEngine riskEngine,
                              DecisionEngine decisionEngine,
                              CaseService caseService,
                              AuditService auditService) {
        this.transactionRepository = transactionRepository;
        this.accountRepository = accountRepository;
        this.assessmentRepository = assessmentRepository;
        this.validator = validator;
        this.riskEngine = riskEngine;
        this.decisionEngine = decisionEngine;
        this.caseService = caseService;
        this.auditService = auditService;
    }

    @Transactional
    public Transaction process(TransactionDtos.CreateRequest request) {

        // 1. Idempotency — a retried submission returns the original outcome
        var existing = transactionRepository.findByReference(request.reference());
        if (existing.isPresent()) {
            log.debug("Idempotent replay for reference {}", request.reference());
            return existing.get();
        }

        // 2. Resolve accounts with a write lock on the debited account
        Account source = accountRepository
                .findByAccountNumberForUpdate(request.sourceAccountNumber())
                .orElseThrow(() -> new ApiExceptions.NotFoundException(
                        "Source account not found: " + request.sourceAccountNumber()));

        Account dest = accountRepository
                .findByAccountNumber(request.destAccountNumber())
                .orElseThrow(() -> new ApiExceptions.NotFoundException(
                        "Destination account not found: " + request.destAccountNumber()));

        // 3. Validation stage
        validator.validate(request, source, dest);

        // 4. Risk scoring
        Instant occurredAt = request.occurredAt() == null ? Instant.now() : request.occurredAt();
        RiskContext ctx = buildContext(source, dest, request.amount(), request.channel(),
                occurredAt, request.trustOrDefault(), request.geoOrDefault());

        long started = System.nanoTime();
        ScoringResult scoring = riskEngine.score(ctx);
        long elapsedMs = (System.nanoTime() - started) / 1_000_000;

        // 5. Decision
        DecisionEngine.Outcome outcome =
                decisionEngine.decide(scoring.getFinalScore(), scoring.getRuleScore());

        // 6. Settlement — funds move only on ALLOW
        TransactionStatus status = switch (outcome.decision()) {
            case ALLOW -> {
                source.setBalance(source.getBalance().subtract(request.amount()));
                dest.setBalance(dest.getBalance().add(request.amount()));
                accountRepository.save(source);
                accountRepository.save(dest);
                yield TransactionStatus.APPROVED;
            }
            case REVIEW -> TransactionStatus.UNDER_REVIEW;
            case BLOCK -> TransactionStatus.BLOCKED;
        };

        // 7. Persist
        Transaction txn = transactionRepository.save(Transaction.builder()
                .reference(request.reference())
                .sourceAccount(source)
                .destAccount(dest)
                .amount(request.amount())
                .channel(request.channel())
                .status(status)
                .deviceId(request.deviceId())
                .deviceTrustScore(request.trustOrDefault())
                .geoDistanceKm(request.geoOrDefault())
                .occurredAt(occurredAt)
                .build());

        RiskAssessment assessment = assessmentRepository.save(RiskAssessment.builder()
                .transaction(txn)
                .ruleScore(scoring.getRuleScore())
                .anomalyScore(scoring.getAnomalyScore())
                .velocityScore(scoring.getVelocityScore())
                .finalScore(scoring.getFinalScore())
                .riskLevel(outcome.riskLevel())
                .decision(outcome.decision())
                .triggeredRules(String.join("|", scoring.getTriggeredRules()))
                .explanation(scoring.getExplanation())
                .evaluationMs(elapsedMs)
                .build());
        txn.setAssessment(assessment);

        // 8. Alerts — anything not cleanly allowed opens a case
        if (outcome.decision() != Decision.ALLOW) {
            caseService.openCase(txn, outcome.riskLevel(), scoring.getExplanation());
        }

        auditService.record("TRANSACTION_PROCESSED", "transaction", txn.getId().toString(),
                String.format("ref=%s decision=%s score=%.2f rules=%s",
                        txn.getReference(), outcome.decision(),
                        scoring.getFinalScore(), scoring.getTriggeredRules()));

        return txn;
    }

    /** Scores a transaction without persisting anything. */
    @Transactional(readOnly = true)
    public ScoringResult simulate(TransactionDtos.SimulateRequest request) {
        Account source = accountRepository.findByAccountNumber(request.sourceAccountNumber())
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Source account not found"));
        Account dest = accountRepository.findByAccountNumber(request.destAccountNumber())
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Destination account not found"));

        RiskContext ctx = buildContext(source, dest, request.amount(), request.channel(),
                request.occurredAt() == null ? Instant.now() : request.occurredAt(),
                request.deviceTrustScore() == null ? 50.0 : request.deviceTrustScore(),
                request.geoDistanceKm() == null ? 0.0 : request.geoDistanceKm());

        return riskEngine.score(ctx);
    }

    private RiskContext buildContext(Account source, Account dest, BigDecimal amount,
                                     Channel channel, Instant occurredAt,
                                     double trust, double geo) {
        Instant since24h = occurredAt.minus(1, ChronoUnit.DAYS);
        Instant since7d = occurredAt.minus(7, ChronoUnit.DAYS);

        Double avg = transactionRepository.averageAmountBySource(source);

        return RiskContext.builder()
                .sourceAccount(source)
                .destAccount(dest)
                .amount(amount)
                .channel(channel)
                .occurredAt(occurredAt)
                .deviceTrustScore(trust)
                .geoDistanceKm(geo)
                .txnCount24h(transactionRepository.countRecentBySource(source, since24h))
                .distinctBeneficiaries7d(
                        transactionRepository.countDistinctBeneficiaries(source, since7d))
                .dailyOutflow(transactionRepository.sumRecentBySource(source, since24h))
                .averageAmount(avg == null ? null : BigDecimal.valueOf(avg))
                .newBeneficiary(transactionRepository.countBetween(source, dest) == 0)
                .build();
    }

    @Transactional(readOnly = true)
    public Page<Transaction> findAll(Pageable pageable) {
        return transactionRepository.findAll(pageable);
    }

    @Transactional(readOnly = true)
    public Page<Transaction> findByStatus(TransactionStatus status, Pageable pageable) {
        return transactionRepository.findByStatus(status, pageable);
    }

    @Transactional(readOnly = true)
    public Transaction findByReference(String reference) {
        return transactionRepository.findByReference(reference)
                .orElseThrow(() -> new ApiExceptions.NotFoundException(
                        "Transaction not found: " + reference));
    }
}
