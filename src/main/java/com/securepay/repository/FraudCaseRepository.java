package com.securepay.repository;

import com.securepay.domain.FraudCase;
import com.securepay.domain.enums.CaseStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.UUID;

public interface FraudCaseRepository extends JpaRepository<FraudCase, UUID> {

    Page<FraudCase> findByStatus(CaseStatus status, Pageable pageable);

    long countByStatusNot(CaseStatus status);

    @Query("select coalesce(max(c.caseNumber), 0) from FraudCase c")
    Long maxCaseNumber();
}
