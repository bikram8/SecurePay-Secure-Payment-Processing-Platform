package com.securepay.service;

import com.securepay.domain.FraudRule;
import com.securepay.dto.RuleDtos;
import com.securepay.exception.ApiExceptions;
import com.securepay.repository.FraudRuleRepository;
import com.securepay.service.fraud.RuleType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

/** Runtime administration of fraud rules. */
@Service
public class RuleService {

    private final FraudRuleRepository ruleRepository;
    private final AuditService auditService;

    public RuleService(FraudRuleRepository ruleRepository, AuditService auditService) {
        this.ruleRepository = ruleRepository;
        this.auditService = auditService;
    }

    @Transactional(readOnly = true)
    public List<FraudRule> findAll() {
        return ruleRepository.findAll();
    }

    @Transactional
    public FraudRule create(RuleDtos.CreateRequest request) {
        if (ruleRepository.existsByCode(request.code())) {
            throw new ApiExceptions.ConflictException("Rule code already exists");
        }
        validateRuleType(request.ruleType());

        FraudRule rule = ruleRepository.save(FraudRule.builder()
                .code(request.code())
                .description(request.description())
                .ruleType(request.ruleType())
                .threshold(request.threshold())
                .secondaryThreshold(request.secondaryThreshold())
                .weight(request.weight())
                .active(true)
                .build());

        auditService.record("RULE_CREATED", "fraud_rule", rule.getId().toString(),
                "code=" + rule.getCode() + " weight=" + rule.getWeight());
        return rule;
    }

    @Transactional
    public FraudRule update(UUID id, RuleDtos.UpdateRequest request) {
        FraudRule rule = ruleRepository.findById(id)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Rule not found"));

        String before = "weight=" + rule.getWeight() + " active=" + rule.isActive();

        if (request.weight() != null) rule.setWeight(request.weight());
        if (request.active() != null) rule.setActive(request.active());
        if (request.threshold() != null) rule.setThreshold(request.threshold());
        if (request.secondaryThreshold() != null) rule.setSecondaryThreshold(request.secondaryThreshold());
        if (request.description() != null) rule.setDescription(request.description());

        FraudRule saved = ruleRepository.save(rule);
        auditService.record("RULE_UPDATED", "fraud_rule", id.toString(),
                "before[" + before + "] after[weight=" + saved.getWeight()
                        + " active=" + saved.isActive() + "]");
        return saved;
    }

    @Transactional
    public void delete(UUID id) {
        FraudRule rule = ruleRepository.findById(id)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Rule not found"));
        String code = rule.getCode();
        ruleRepository.delete(rule);
        auditService.record("RULE_DELETED", "fraud_rule", id.toString(), "code=" + code);
    }

    private void validateRuleType(String type) {
        try {
            RuleType.valueOf(type);
        } catch (IllegalArgumentException ex) {
            throw new ApiExceptions.ValidationException(
                    "Unknown rule type '" + type + "'. Valid types: "
                    + java.util.Arrays.toString(RuleType.values()));
        }
    }

    public static RuleDtos.RuleResponse toDto(FraudRule r) {
        return new RuleDtos.RuleResponse(
                r.getId().toString(), r.getCode(), r.getDescription(),
                r.getRuleType(), r.getThreshold(), r.getSecondaryThreshold(),
                r.getWeight(), r.isActive(), r.getUpdatedAt());
    }
}
