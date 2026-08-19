package com.securepay.domain;

import com.securepay.domain.enums.Channel;
import com.securepay.domain.enums.TransactionStatus;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "transactions",
       indexes = {
           @Index(name = "idx_txn_reference", columnList = "reference"),
           @Index(name = "idx_txn_source_time", columnList = "source_account_id, occurred_at"),
           @Index(name = "idx_txn_dest_time", columnList = "dest_account_id, occurred_at")
       })
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class Transaction {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    /** Client-supplied idempotency key. A repeat submission returns the original result. */
    @Column(nullable = false, unique = true, length = 64)
    private String reference;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "source_account_id", nullable = false)
    private Account sourceAccount;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "dest_account_id", nullable = false)
    private Account destAccount;

    @Column(nullable = false, precision = 18, scale = 2)
    private BigDecimal amount;

    @Column(nullable = false, length = 3)
    @Builder.Default
    private String currency = "INR";

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private Channel channel;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    @Builder.Default
    private TransactionStatus status = TransactionStatus.PENDING;

    @Column(name = "device_id", length = 128)
    private String deviceId;

    @Column(name = "device_trust_score")
    @Builder.Default
    private double deviceTrustScore = 50.0;

    @Column(name = "ip_address", length = 45)
    private String ipAddress;

    @Column(name = "geo_distance_km")
    @Builder.Default
    private double geoDistanceKm = 0.0;

    @Column(name = "occurred_at", nullable = false)
    private Instant occurredAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @OneToOne(mappedBy = "transaction", cascade = CascadeType.ALL, fetch = FetchType.LAZY)
    private RiskAssessment assessment;

    @PrePersist
    void onCreate() {
        if (createdAt == null) createdAt = Instant.now();
        if (occurredAt == null) occurredAt = createdAt;
    }
}
