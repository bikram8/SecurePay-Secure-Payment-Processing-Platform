package com.securepay.service;

import com.securepay.domain.*;
import com.securepay.domain.enums.CaseStatus;
import com.securepay.domain.enums.Resolution;
import com.securepay.domain.enums.RiskLevel;
import com.securepay.dto.CaseDtos;
import com.securepay.exception.ApiExceptions;
import com.securepay.repository.CaseNoteRepository;
import com.securepay.repository.FraudCaseRepository;
import com.securepay.repository.UserRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Investigation workflow for transactions the Decision Engine did not clear. */
@Service
public class CaseService {

    private final FraudCaseRepository caseRepository;
    private final CaseNoteRepository noteRepository;
    private final UserRepository userRepository;
    private final AuditService auditService;

    public CaseService(FraudCaseRepository caseRepository,
                       CaseNoteRepository noteRepository,
                       UserRepository userRepository,
                       AuditService auditService) {
        this.caseRepository = caseRepository;
        this.noteRepository = noteRepository;
        this.userRepository = userRepository;
        this.auditService = auditService;
    }

    @Transactional
    public FraudCase openCase(Transaction txn, RiskLevel severity, String explanation) {
        long next = caseRepository.maxCaseNumber() + 1;

        FraudCase fraudCase = caseRepository.save(FraudCase.builder()
                .caseNumber(next)
                .transaction(txn)
                .title(String.format("%s risk %s transfer of %.2f",
                        severity, txn.getChannel(), txn.getAmount()))
                .severity(severity)
                .status(CaseStatus.OPEN)
                .build());

        auditService.record("CASE_OPENED", "case", fraudCase.getId().toString(),
                "caseNumber=" + next + " severity=" + severity);
        return fraudCase;
    }

    @Transactional(readOnly = true)
    public Page<FraudCase> findAll(Pageable pageable) {
        return caseRepository.findAll(pageable);
    }

    @Transactional(readOnly = true)
    public Page<FraudCase> findByStatus(CaseStatus status, Pageable pageable) {
        return caseRepository.findByStatus(status, pageable);
    }

    @Transactional(readOnly = true)
    public FraudCase findById(UUID id) {
        return caseRepository.findById(id)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Case not found"));
    }

    @Transactional
    public FraudCase update(UUID id, CaseDtos.UpdateRequest request) {
        FraudCase fraudCase = findById(id);

        if (fraudCase.getStatus() == CaseStatus.CLOSED) {
            throw new ApiExceptions.ValidationException("A closed case cannot be modified");
        }

        if (request.assignedToUsername() != null) {
            User assignee = userRepository.findByUsername(request.assignedToUsername())
                    .orElseThrow(() -> new ApiExceptions.NotFoundException(
                            "User not found: " + request.assignedToUsername()));
            fraudCase.setAssignedTo(assignee);
        }

        if (request.resolution() != null) {
            fraudCase.setResolution(request.resolution());
        }

        if (request.status() != null) {
            // Closing demands a stated outcome — otherwise the audit trail is useless
            if (request.status() == CaseStatus.CLOSED
                    && fraudCase.getResolution() == null
                    && request.resolution() == null) {
                throw new ApiExceptions.ValidationException(
                        "A resolution is required to close a case");
            }
            fraudCase.setStatus(request.status());
            if (request.status() == CaseStatus.CLOSED) {
                fraudCase.setClosedAt(Instant.now());
            }
        }

        FraudCase saved = caseRepository.save(fraudCase);
        auditService.record("CASE_UPDATED", "case", id.toString(),
                "status=" + saved.getStatus() + " resolution=" + saved.getResolution());
        return saved;
    }

    @Transactional
    public CaseNote addNote(UUID caseId, String body, String username) {
        FraudCase fraudCase = findById(caseId);
        User author = userRepository.findByUsername(username)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("User not found"));

        CaseNote note = noteRepository.save(CaseNote.builder()
                .fraudCase(fraudCase)
                .author(author)
                .body(body)
                .build());

        auditService.record("CASE_NOTE_ADDED", "case", caseId.toString(), null);
        return note;
    }

    @Transactional(readOnly = true)
    public List<CaseNote> listNotes(UUID caseId) {
        findById(caseId);
        return noteRepository.findByFraudCaseIdOrderByCreatedAtAsc(caseId);
    }

    @Transactional(readOnly = true)
    public long countOpen() {
        return caseRepository.countByStatusNot(CaseStatus.CLOSED);
    }
}
