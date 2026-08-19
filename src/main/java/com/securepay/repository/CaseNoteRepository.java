package com.securepay.repository;

import com.securepay.domain.CaseNote;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface CaseNoteRepository extends JpaRepository<CaseNote, UUID> {
    List<CaseNote> findByFraudCaseIdOrderByCreatedAtAsc(UUID caseId);
}
