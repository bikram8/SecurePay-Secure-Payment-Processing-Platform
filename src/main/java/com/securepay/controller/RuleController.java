package com.securepay.controller;

import com.securepay.dto.RuleDtos;
import com.securepay.service.RuleService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/rules")
@Tag(name = "Fraud Rules", description = "Runtime tuning of detection rules")
public class RuleController {

    private final RuleService ruleService;

    public RuleController(RuleService ruleService) {
        this.ruleService = ruleService;
    }

    @GetMapping
    @Operation(summary = "List all rules")
    public List<RuleDtos.RuleResponse> list() {
        return ruleService.findAll().stream().map(RuleService::toDto).toList();
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Create a rule (ADMIN only)")
    public ResponseEntity<RuleDtos.RuleResponse> create(
            @Valid @RequestBody RuleDtos.CreateRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(RuleService.toDto(ruleService.create(request)));
    }

    @PatchMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Retune a rule's weight, thresholds or active state (ADMIN only)")
    public RuleDtos.RuleResponse update(@PathVariable UUID id,
                                        @Valid @RequestBody RuleDtos.UpdateRequest request) {
        return RuleService.toDto(ruleService.update(id, request));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Delete a rule (ADMIN only)")
    public void delete(@PathVariable UUID id) {
        ruleService.delete(id);
    }
}
