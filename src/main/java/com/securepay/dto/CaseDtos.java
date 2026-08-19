package com.securepay.dto;

import com.securepay.domain.enums.CaseStatus;
import com.securepay.domain.enums.Resolution;
import com.securepay.domain.enums.RiskLevel;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;

public class CaseDtos {

    public record CaseResponse(
            String id,
            Long caseNumber,
            String transactionReference,
            String title,
            CaseStatus status,
            RiskLevel severity,
            String assignedTo,
            Resolution resolution,
            Instant openedAt,
            Instant closedAt) {}

    public record UpdateRequest(
            CaseStatus status,
            String assignedToUsername,
            Resolution resolution) {}

    public record NoteRequest(
            @NotBlank @Size(max = 4000) String body) {}

    public record NoteResponse(
            String id,
            String author,
            String body,
            Instant createdAt) {}
}
