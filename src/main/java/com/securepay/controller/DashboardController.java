package com.securepay.controller;

import com.securepay.domain.enums.RiskLevel;
import com.securepay.repository.*;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Dashboard & Audit", description = "Operational metrics and the audit trail")
public class DashboardController {

    private final TransactionRepository transactionRepository;
    private final AccountRepository accountRepository;
    private final RiskAssessmentRepository assessmentRepository;
    private final FraudCaseRepository caseRepository;
    private final AuditLogRepository auditRepository;

    public DashboardController(TransactionRepository transactionRepository,
                               AccountRepository accountRepository,
                               RiskAssessmentRepository assessmentRepository,
                               FraudCaseRepository caseRepository,
                               AuditLogRepository auditRepository) {
        this.transactionRepository = transactionRepository;
        this.accountRepository = accountRepository;
        this.assessmentRepository = assessmentRepository;
        this.caseRepository = caseRepository;
        this.auditRepository = auditRepository;
    }

    @GetMapping("/dashboard")
    @Operation(summary = "Aggregate operational metrics")
    public Map<String, Object> dashboard() {
        Map<String, Object> totals = new LinkedHashMap<>();
        totals.put("transactions", transactionRepository.count());
        totals.put("accounts", accountRepository.count());
        totals.put("openCases", caseRepository.countByStatusNot(
                com.securepay.domain.enums.CaseStatus.CLOSED));

        Map<String, Long> distribution = new LinkedHashMap<>();
        for (RiskLevel level : RiskLevel.values()) {
            distribution.put(level.name(), assessmentRepository.countByRiskLevel(level));
        }

        Map<String, Object> averages = new LinkedHashMap<>();
        Double avgScore = assessmentRepository.averageScore();
        Double avgMs = assessmentRepository.averageEvaluationMs();
        averages.put("riskScore", avgScore == null ? 0.0
                : Math.round(avgScore * 100.0) / 100.0);
        averages.put("evaluationMs", avgMs == null ? 0.0
                : Math.round(avgMs * 10.0) / 10.0);

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("totals", totals);
        response.put("riskDistribution", distribution);
        response.put("averages", averages);
        return response;
    }

    @GetMapping("/audit")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Read the audit trail (ADMIN only)")
    public List<Map<String, Object>> audit(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size,
            @RequestParam(required = false) String action) {

        var pageable = PageRequest.of(page, Math.min(size, 200));
        var results = (action == null)
                ? auditRepository.findAllByOrderByOccurredAtDesc(pageable)
                : auditRepository.findByActionOrderByOccurredAtDesc(action, pageable);

        return results.stream().map(a -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", a.getId());
            m.put("actor", a.getActor());
            m.put("action", a.getAction());
            m.put("entityType", a.getEntityType());
            m.put("entityId", a.getEntityId());
            m.put("details", a.getDetails());
            m.put("occurredAt", a.getOccurredAt());
            return m;
        }).toList();
    }
}
