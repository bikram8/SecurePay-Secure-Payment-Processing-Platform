# Software Requirements Specification

**SecurePay — Secure Payment Processing & Fraud Detection Platform**
Version 1.0

---

## 1. Introduction

### 1.1 Purpose
Specifies the requirements for SecurePay, a payment decisioning platform. Intended
for evaluators, maintainers, and the analysts and investigators who operate it.

### 1.2 Scope
SecurePay accepts payment instructions, validates them against business rules,
scores them for fraud risk, and routes each to one of three outcomes: ALLOW,
REVIEW, or BLOCK. Approved transfers settle immediately. Anything else opens an
investigation case. Every action is audited.

The system decides; it does not clear or settle with an external network.

### 1.3 Definitions

| Term | Meaning |
|---|---|
| KYC | Know Your Customer — identity verification tier (1–3) |
| Velocity | Rate of transactions over a time window |
| Fan-out | Count of distinct beneficiaries in a window |
| Escalation floor | Rule score that forces a decision regardless of the fused score |
| Idempotency | Repeating a request produces no additional effect |

---

## 2. Overall Description

### 2.1 User classes

| Role | Responsibilities | Privileges |
|---|---|---|
| **Analyst** | Day-to-day monitoring | Submit and view transactions, simulate scores, view rules and cases |
| **Investigator** | Case handling | Analyst rights, plus open accounts, assign and resolve cases, add notes |
| **Admin** | System ownership | All rights, plus user provisioning, rule tuning, audit access |

### 2.2 Operating environment
Java 21, Spring Boot 3.3.5. H2 in-memory for development; PostgreSQL 16 for
production. Deployed as a Docker container.

### 2.3 Constraints
- Schema is owned by Flyway; the application must refuse to start if entities disagree.
- Fraud rules must be tunable without redeployment.
- The audit log must be append-only.
- No secrets in source control.
- Funds must never move for a transaction that was not explicitly allowed.

---

## 3. Functional Requirements

### 3.1 Authentication and Authorization

| ID | Requirement | Priority | Verified by |
|---|---|---|---|
| FR-1.1 | Authenticate by username and password, issuing an access and refresh token pair | High | `loginSucceeds` |
| FR-1.2 | Store passwords only as BCrypt hashes; never return them | High | `passwordNeverLeaks` |
| FR-1.3 | Reject a refresh token presented as an access token | High | `refreshTokenRejectedAsAccessToken` |
| FR-1.4 | Reject tampered or expired tokens | High | `tamperedTokenRejected` |
| FR-1.5 | Return identical responses for unknown user and wrong password | Medium | `unknownUserIndistinguishable` |
| FR-1.6 | Lock an account after 5 consecutive failures | Medium | `accountLocksAfterRepeatedFailures` |
| FR-1.7 | Enforce the minimum role on every endpoint | High | `analystCannotRegister`, `auditRestrictedToAdmin` |

### 3.2 Transaction validation

| ID | Requirement | Priority | Verified by |
|---|---|---|---|
| FR-2.1 | Reject non-positive amounts | High | `negativeAmountRejected` |
| FR-2.2 | Reject transfers where source equals destination | High | `selfTransferRejected` |
| FR-2.3 | Reject transfers exceeding the available balance | High | `insufficientFundsRejected` |
| FR-2.4 | Enforce per-KYC-tier amount caps | High | `kycCapEnforced` |
| FR-2.5 | Enforce the account daily aggregate limit | High | `TransactionValidator` |
| FR-2.6 | Reject transfers involving a non-active account | High | `frozenAccountRejected` |
| FR-2.7 | Reject future-dated transactions | Medium | `futureDatedRejected` |
| FR-2.8 | Return 404 for an unknown account | Medium | `unknownAccountRejected` |
| FR-2.9 | Return 400 for an invalid channel or malformed body | Medium | `invalidChannelRejected` |

### 3.3 Risk scoring

| ID | Requirement | Priority | Verified by |
|---|---|---|---|
| FR-3.1 | Fuse rule, anomaly and velocity signals with configurable weights summing to 1.0 | High | `defaultWeightsValid`, `invalidWeightsRejected` |
| FR-3.2 | Keep every score component within 0–100 | High | `scoreComponentsBounded`, `scoreBounded` |
| FR-3.3 | Score anomaly by deviation from the account's own baseline | High | `AnomalyDetectorTest` (6 tests) |
| FR-3.4 | Grow amount deviation logarithmically, not linearly | Medium | `deviationIsLogarithmic` |
| FR-3.5 | Score velocity from transaction rate, fan-out, limit usage and account age | High | `VelocityAnalyzerTest` (6 tests) |
| FR-3.6 | Produce a plain-language explanation for every assessment | Medium | `assessmentIsExplained` |
| FR-3.7 | Persist every assessment with its component scores | High | `benignTransferApproved` |

### 3.4 Rule engine

| ID | Requirement | Priority | Verified by |
|---|---|---|---|
| FR-4.1 | Store rules in the database, not in source code | High | `defaultRulesSeeded` |
| FR-4.2 | Allow admins to retune weights at runtime | High | `adminCanRetuneWeight` |
| FR-4.3 | Apply a deactivated rule's absence on the next transaction | High | `deactivatedRuleStopsFiring` |
| FR-4.4 | Apply a newly created rule immediately | Medium | `newRuleTakesEffect` |
| FR-4.5 | Skip an unrecognised rule type without aborting the assessment | High | `unknownTypeIsSkipped` |
| FR-4.6 | Reject an unknown rule type at creation time | Medium | `unknownRuleTypeRejected` |
| FR-4.7 | Cap total rule score at 100 | Medium | `RuleEngine` |

### 3.5 Decision engine

| ID | Requirement | Priority | Verified by |
|---|---|---|---|
| FR-5.1 | Classify as LOW/MEDIUM/HIGH at configurable thresholds | High | `DecisionEngineTest` (5 tests) |
| FR-5.2 | Map risk levels to ALLOW/REVIEW/BLOCK | High | `exactlyHighThreshold` |
| FR-5.3 | Force escalation when the rule score alone crosses its floor | High | `ruleEscalationForcesBlock`, `ruleEscalationForcesReview` |
| FR-5.4 | Treat threshold boundaries as inclusive | Medium | `escalationBoundaryInclusive` |

### 3.6 Settlement

| ID | Requirement | Priority | Verified by |
|---|---|---|---|
| FR-6.1 | Debit and credit only on an ALLOW decision | **Critical** | `highRiskHeldWithoutSettlement` |
| FR-6.2 | Credit the destination by exactly the debited amount | High | `destinationCredited` |
| FR-6.3 | Treat a repeated reference as idempotent | **Critical** | `duplicateReferenceIsIdempotent` |
| FR-6.4 | Never allow a balance to go negative under concurrency | **Critical** | `concurrentDebitsDoNotOverdraw` |
| FR-6.5 | Settle only once when the same reference arrives concurrently | **Critical** | `concurrentDuplicateReferenceSettlesOnce` |

### 3.7 Case management

| ID | Requirement | Priority | Verified by |
|---|---|---|---|
| FR-7.1 | Open a case for any non-ALLOW decision | High | `nonAllowOpensCase` |
| FR-7.2 | Assign a sequential case number | Low | `caseHasSequentialNumber` |
| FR-7.3 | Require a resolution to close a case | High | `closeRequiresResolution` |
| FR-7.4 | Prevent modification of a closed case | Medium | `closedCaseIsImmutable` |
| FR-7.5 | Restrict case modification to investigators and admins | High | `analystCannotModifyCase` |
| FR-7.6 | Support assignment and investigator notes | Medium | `caseCanBeAssigned`, `notesRoundTrip` |

### 3.8 Audit and monitoring

| ID | Requirement | Priority | Verified by |
|---|---|---|---|
| FR-8.1 | Record authentication, transactions, rule and case changes | High | `AuditAndDashboardIT` (4 tests) |
| FR-8.2 | Persist audit records even when the business transaction rolls back | High | `failedLoginAudited` |
| FR-8.3 | Restrict audit access to admins | High | `auditRestrictedToAdmin` |
| FR-8.4 | Expose aggregate operational metrics | Medium | `dashboardShape` |
| FR-8.5 | Expose an unauthenticated health probe | Medium | `healthIsPublic` |

---

## 4. Non-Functional Requirements

### 4.1 Performance

| ID | Requirement | Target | Measured |
|---|---|---|---|
| NFR-1.1 | Risk evaluation latency | < 100 ms | **4.5–6.7 ms mean** |
| NFR-1.2 | Application startup | < 30 s | **8.5 s** |
| NFR-1.3 | Connection pool sized for concurrent load | ≥ 20 | HikariCP, 20 |

### 4.2 Reliability and data integrity

| ID | Requirement | Verified by |
|---|---|---|
| NFR-2.1 | The processing pipeline is atomic — no partial settlement | `@Transactional` on `TransactionService.process` |
| NFR-2.2 | A malformed rule cannot prevent scoring | `RuleEngine` try/catch per rule |
| NFR-2.3 | Concurrent debits cannot produce a lost update | `concurrentDebitsDoNotOverdraw` |
| NFR-2.4 | The application refuses to start on a schema mismatch | `ddl-auto: validate` |
| NFR-2.5 | The application refuses to start on invalid risk configuration | `RiskPropertiesTest` |

### 4.3 Security

| ID | Requirement |
|---|---|
| NFR-3.1 | No stack trace or internal class name in any response |
| NFR-3.2 | All queries parameterised via JPA |
| NFR-3.3 | Secrets supplied by environment variable |
| NFR-3.4 | JWT signing key at least 32 bytes, enforced at startup |
| NFR-3.5 | Container runs as a non-root user |
| NFR-3.6 | Requests rate limited per client |

### 4.4 Maintainability

| ID | Requirement | Target | Achieved |
|---|---|---|---|
| NFR-4.1 | Line coverage | ≥ 75% | **83%** |
| NFR-4.2 | Fraud engine coverage | ≥ 90% | **98.8%** |
| NFR-4.3 | Unit and integration tests separated by phase | — | Surefire / Failsafe |
| NFR-4.4 | CI gates merges on both databases | — | `.github/workflows/ci.yml` |

### 4.5 Portability

| ID | Requirement | Verified |
|---|---|---|
| NFR-5.1 | Runs on H2 and PostgreSQL from the same migrations | Both booted and exercised |
| NFR-5.2 | Deployable as a single container | Multi-stage Dockerfile |

---

## 5. Data Model

Eight tables. Full DDL in `src/main/resources/db/migration/V1__initial_schema.sql`.

```
users 1──* fraud_cases (assigned_to)      accounts 1──* transactions (source)
users 1──* case_notes (author)            accounts 1──* transactions (dest)
fraud_cases 1──* case_notes               transactions 1──1 risk_assessments
transactions 1──* fraud_cases
```

Key constraints: unique `transactions.reference` (idempotency), `amount > 0`,
`source_account_id <> dest_account_id`, `balance >= 0`, `kyc_level BETWEEN 1 AND 3`,
and `@Version` on `accounts` for optimistic locking.

---

## 6. Verification Summary

| Suite | Tests | Type |
|---|---|---|
| `DecisionEngineTest` | 9 | Unit |
| `RuleFactoryTest` | 9 | Unit |
| `AnomalyDetectorTest` | 6 | Unit |
| `VelocityAnalyzerTest` | 6 | Unit |
| `RiskPropertiesTest` | 3 | Unit |
| `TransactionControllerIT` | 20 | Integration |
| `CaseAndRuleControllerIT` | 16 | Integration |
| `AuthControllerIT` | 13 | Integration |
| `AuditAndDashboardIT` | 10 | Integration |
| `ConcurrencyIT` | 2 | Integration (multi-threaded) |
| **Total** | **94** | All passing |

---

## 7. Assumptions and Dependencies

1. Device trust scores and geo-distance are supplied by the caller; SecurePay does
   not compute them.
2. Anomaly detection is statistical rather than learned — explainable by design,
   at the cost of not catching genuinely novel patterns.
3. Seeded demo data is illustrative, not a realistic fraud base rate.
4. A single application instance is assumed for rate limiting; horizontal scaling
   requires shared counters.
