package com.securepay.domain;

import com.securepay.domain.enums.Decision;
import com.securepay.domain.enums.RiskLevel;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.util.UUID;

/**
 * Output of the Fraud/Risk Engine for one transaction.
 * Persisted so every decision is reproducible and auditable after the fact.
 */
@Entity
@Table(name = "risk_assessments")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class RiskAssessment {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "transaction_id", nullable = false, unique = true)
    private Transaction transaction;

    /** Deterministic rule component, 0-100. */
    @Column(name = "rule_score", nullable = false)
    private double ruleScore;

    /** Statistical deviation component, 0-100. */
    @Column(name = "anomaly_score", nullable = false)
    private double anomalyScore;

    /** Velocity/behavioural component, 0-100. */
    @Column(name = "velocity_score", nullable = false)
    private double velocityScore;

    @Column(name = "final_score", nullable = false)
    private double finalScore;

    @Enumerated(EnumType.STRING)
    @Column(name = "risk_level", nullable = false, length = 8)
    private RiskLevel riskLevel;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 8)
    private Decision decision;

    /** Pipe-delimited rule codes that fired. */
    @Column(name = "triggered_rules", length = 1000)
    private String triggeredRules;

    @Column(length = 1000)
    private String explanation;

    @Column(name = "evaluated_at", nullable = false)
    private Instant evaluatedAt;

    @Column(name = "evaluation_ms")
    private long evaluationMs;

    @PrePersist
    void onCreate() {
        if (evaluatedAt == null) evaluatedAt = Instant.now();
    }
}
