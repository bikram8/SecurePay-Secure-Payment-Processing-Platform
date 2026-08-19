package com.securepay.domain;

import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.util.UUID;

/**
 * A configurable rule. Stored in the database rather than hardcoded so that
 * risk officers can retune weights without a redeployment.
 */
@Entity
@Table(name = "fraud_rules")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class FraudRule {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, unique = true, length = 48)
    private String code;

    @Column(nullable = false, length = 255)
    private String description;

    /** Discriminator consumed by RuleFactory to build the evaluator. */
    @Column(name = "rule_type", nullable = false, length = 32)
    private String ruleType;

    /** Comparison threshold, interpreted per rule type. */
    @Column(nullable = false)
    private double threshold;

    /** Secondary threshold for compound rules (e.g. age AND amount). */
    @Column(name = "secondary_threshold")
    private Double secondaryThreshold;

    /** Points contributed to the rule score when this rule fires. */
    @Column(nullable = false)
    private double weight;

    @Column(nullable = false)
    @Builder.Default
    private boolean active = true;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @PrePersist @PreUpdate
    void touch() {
        updatedAt = Instant.now();
    }
}
