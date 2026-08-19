package com.securepay.repository;

import com.securepay.domain.FraudRule;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface FraudRuleRepository extends JpaRepository<FraudRule, UUID> {
    List<FraudRule> findByActiveTrue();
    Optional<FraudRule> findByCode(String code);
    boolean existsByCode(String code);
}
