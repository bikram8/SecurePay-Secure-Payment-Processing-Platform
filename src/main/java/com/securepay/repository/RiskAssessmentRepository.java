package com.securepay.repository;

import com.securepay.domain.RiskAssessment;
import com.securepay.domain.enums.RiskLevel;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.UUID;

public interface RiskAssessmentRepository extends JpaRepository<RiskAssessment, UUID> {

    long countByRiskLevel(RiskLevel level);

    @Query("select avg(r.finalScore) from RiskAssessment r")
    Double averageScore();

    @Query("select avg(r.evaluationMs) from RiskAssessment r")
    Double averageEvaluationMs();

    @Query("select r.riskLevel, count(r) from RiskAssessment r group by r.riskLevel")
    List<Object[]> countGroupedByRiskLevel();
}
