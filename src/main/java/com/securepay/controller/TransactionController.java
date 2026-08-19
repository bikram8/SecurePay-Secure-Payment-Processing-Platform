package com.securepay.controller;

import com.securepay.domain.RiskAssessment;
import com.securepay.domain.Transaction;
import com.securepay.domain.enums.TransactionStatus;
import com.securepay.dto.TransactionDtos;
import com.securepay.service.TransactionService;
import com.securepay.service.fraud.DecisionEngine;
import com.securepay.service.fraud.ScoringResult;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Arrays;
import java.util.List;

@RestController
@RequestMapping("/api/v1/transactions")
@Tag(name = "Transactions", description = "Submission, retrieval and risk simulation")
public class TransactionController {

    private final TransactionService transactionService;
    private final DecisionEngine decisionEngine;

    public TransactionController(TransactionService transactionService,
                                 DecisionEngine decisionEngine) {
        this.transactionService = transactionService;
        this.decisionEngine = decisionEngine;
    }

    @PostMapping
    @Operation(summary = "Submit a transaction for validation, scoring and decisioning")
    public ResponseEntity<TransactionDtos.TransactionResponse> submit(
            @Valid @RequestBody TransactionDtos.CreateRequest request) {
        Transaction txn = transactionService.process(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(toDto(txn));
    }

    @PostMapping("/simulate")
    @Operation(summary = "Score a hypothetical transaction without persisting it")
    public TransactionDtos.AssessmentResponse simulate(
            @Valid @RequestBody TransactionDtos.SimulateRequest request) {
        ScoringResult result = transactionService.simulate(request);
        var outcome = decisionEngine.decide(result.getFinalScore(), result.getRuleScore());
        return new TransactionDtos.AssessmentResponse(
                result.getRuleScore(), result.getAnomalyScore(), result.getVelocityScore(),
                result.getFinalScore(), outcome.riskLevel(), outcome.decision(),
                result.getTriggeredRules(), result.getExplanation(), 0);
    }

    @GetMapping
    @Operation(summary = "List transactions, optionally filtered by status")
    public Page<TransactionDtos.TransactionResponse> list(
            @RequestParam(required = false) TransactionStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {

        var pageable = PageRequest.of(page, Math.min(size, 200),
                Sort.by(Sort.Direction.DESC, "createdAt"));

        Page<Transaction> result = status == null
                ? transactionService.findAll(pageable)
                : transactionService.findByStatus(status, pageable);

        return result.map(TransactionController::toDto);
    }

    @GetMapping("/{reference}")
    @Operation(summary = "Fetch one transaction with its risk assessment")
    public TransactionDtos.TransactionResponse get(@PathVariable String reference) {
        return toDto(transactionService.findByReference(reference));
    }

    static TransactionDtos.TransactionResponse toDto(Transaction t) {
        RiskAssessment a = t.getAssessment();
        TransactionDtos.AssessmentResponse assessment = null;

        if (a != null) {
            List<String> rules = (a.getTriggeredRules() == null || a.getTriggeredRules().isBlank())
                    ? List.of()
                    : Arrays.asList(a.getTriggeredRules().split("\\|"));

            assessment = new TransactionDtos.AssessmentResponse(
                    a.getRuleScore(), a.getAnomalyScore(), a.getVelocityScore(),
                    a.getFinalScore(), a.getRiskLevel(), a.getDecision(),
                    rules, a.getExplanation(), a.getEvaluationMs());
        }

        return new TransactionDtos.TransactionResponse(
                t.getId().toString(),
                t.getReference(),
                t.getSourceAccount().getAccountNumber(),
                t.getDestAccount().getAccountNumber(),
                t.getAmount(),
                t.getCurrency(),
                t.getChannel(),
                t.getStatus(),
                t.getOccurredAt(),
                assessment);
    }
}
