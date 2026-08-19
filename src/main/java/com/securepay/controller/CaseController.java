package com.securepay.controller;

import com.securepay.domain.CaseNote;
import com.securepay.domain.FraudCase;
import com.securepay.domain.enums.CaseStatus;
import com.securepay.dto.CaseDtos;
import com.securepay.service.CaseService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/cases")
@Tag(name = "Case Management", description = "Investigation workflow for flagged transactions")
public class CaseController {

    private final CaseService caseService;

    public CaseController(CaseService caseService) {
        this.caseService = caseService;
    }

    @GetMapping
    @Operation(summary = "List cases, optionally filtered by status")
    public Page<CaseDtos.CaseResponse> list(
            @RequestParam(required = false) CaseStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {

        var pageable = PageRequest.of(page, Math.min(size, 200),
                Sort.by(Sort.Direction.DESC, "openedAt"));

        Page<FraudCase> result = status == null
                ? caseService.findAll(pageable)
                : caseService.findByStatus(status, pageable);

        return result.map(CaseController::toDto);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Fetch one case")
    public CaseDtos.CaseResponse get(@PathVariable UUID id) {
        return toDto(caseService.findById(id));
    }

    @PatchMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN','INVESTIGATOR')")
    @Operation(summary = "Assign or resolve a case (INVESTIGATOR or ADMIN)")
    public CaseDtos.CaseResponse update(@PathVariable UUID id,
                                        @Valid @RequestBody CaseDtos.UpdateRequest request) {
        return toDto(caseService.update(id, request));
    }

    @PostMapping("/{id}/notes")
    @PreAuthorize("hasAnyRole('ADMIN','INVESTIGATOR')")
    @Operation(summary = "Attach an investigation note")
    public ResponseEntity<CaseDtos.NoteResponse> addNote(
            @PathVariable UUID id,
            @Valid @RequestBody CaseDtos.NoteRequest request,
            Authentication authentication) {
        CaseNote note = caseService.addNote(id, request.body(), authentication.getName());
        return ResponseEntity.status(HttpStatus.CREATED).body(noteDto(note));
    }

    @GetMapping("/{id}/notes")
    @Operation(summary = "List notes on a case")
    public List<CaseDtos.NoteResponse> notes(@PathVariable UUID id) {
        return caseService.listNotes(id).stream().map(CaseController::noteDto).toList();
    }

    static CaseDtos.CaseResponse toDto(FraudCase c) {
        return new CaseDtos.CaseResponse(
                c.getId().toString(),
                c.getCaseNumber(),
                c.getTransaction() == null ? null : c.getTransaction().getReference(),
                c.getTitle(),
                c.getStatus(),
                c.getSeverity(),
                c.getAssignedTo() == null ? null : c.getAssignedTo().getUsername(),
                c.getResolution(),
                c.getOpenedAt(),
                c.getClosedAt());
    }

    static CaseDtos.NoteResponse noteDto(CaseNote n) {
        return new CaseDtos.NoteResponse(
                n.getId().toString(),
                n.getAuthor().getUsername(),
                n.getBody(),
                n.getCreatedAt());
    }
}
