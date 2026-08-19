# SecurePay

**Secure Payment Processing & Fraud Detection Platform**

A Spring Boot payment platform that validates transactions, scores them against a
three-signal fraud engine, and routes each one to ALLOW, REVIEW or BLOCK — with a
full audit trail and an investigation workflow behind it.

`Java 21` · `Spring Boot 3.3.5` · `Spring Security` · `JPA/Hibernate` · `Flyway` · `PostgreSQL` · `Docker`

---

## Quick start

```bash
./mvnw spring-boot:run          # macOS / Linux
mvnw.cmd spring-boot:run        # Windows
```

That's it — the wrapper fetches Maven itself, H2 runs in memory, Flyway builds
the schema, and demo data is seeded. The only prerequisite is **JDK 21**.

In VS Code: install the Extension Pack for Java, open the folder, then press
F5 and pick *SecurePay (H2, default)*.

- API docs: http://localhost:8080/swagger-ui.html
- Health: http://localhost:8080/actuator/health

| Username | Password | Role |
|---|---|---|
| `admin` | `Admin@12345` | ADMIN |
| `investigator` | `Invest@12345` | INVESTIGATOR |
| `analyst` | `Analyst@12345` | ANALYST |

### PostgreSQL

```bash
docker compose up --build
```

Or against an existing database:

```bash
SPRING_PROFILES_ACTIVE=postgres \
SPRING_DATASOURCE_URL=jdbc:postgresql://localhost:5432/securepay \
mvn spring-boot:run
```

---

## Architecture

```
                       React / Web Client
                              │  HTTPS + JWT
              ┌───────────────▼────────────────┐
              │      Spring Boot Backend       │
              └───────────────┬────────────────┘
        ┌─────────────────────┼─────────────────────┐
        ▼                     ▼                     ▼
  Authentication        Transaction            Fraud/Risk
  & Authorization         Service                Engine
   JwtService          TransactionService    ┌──────┴───────┐
   SecurityConfig      TransactionValidator  │              │
   @PreAuthorize            │            RuleEngine    AnomalyDetector
        │                   │            (12 rules)    VelocityAnalyzer
        └───────────────────┴─────────────────┬────────────┘
                                              ▼
                                       DecisionEngine
                                 ┌────────────┼────────────┐
                                 ▼            ▼            ▼
                              ALLOW        REVIEW        BLOCK
                                              │
                                    AuditService / CaseService
                                              │
                                    PostgreSQL (Flyway)
```

### Processing pipeline

Every transaction passes through eight ordered stages inside one database transaction:

1. **Idempotency check** — a repeated reference returns the original outcome
2. **Account resolution** — pessimistic write lock on the debited account
3. **Validation** — balance, KYC tier cap, daily limit, account status
4. **Risk scoring** — rules + anomaly + velocity
5. **Decision** — ALLOW / REVIEW / BLOCK
6. **Settlement** — funds move *only* on ALLOW
7. **Persistence** — transaction and its assessment
8. **Alerts** — anything not allowed opens a case; everything is audited

---

## The fraud engine

Three independent signals are fused using externally configurable weights:

| Signal | Weight | What it measures |
|---|---|---|
| **Rules** | 0.50 | Deterministic policy — 12 rules stored in the database |
| **Anomaly** | 0.25 | Deviation from the account's own baseline (amount, geo, device, hour) |
| **Velocity** | 0.25 | Burst behaviour — transaction rate, beneficiary fan-out, limit usage |

The anomaly detector is deliberately **not** a machine-learning model. Every point
of its score traces to a named input, which matters when a decision has to be
defended to a regulator or a customer. Amount deviation grows logarithmically, so
a 20× spend is not scored as twice as suspicious as a 10× spend.

### Escalation floors

Weighted fusion can dilute strong evidence: a transaction firing six independent
rules may still land mid-band because rules carry only half the total weight. So
the Decision Engine applies mandatory floors — `ruleScore ≥ 75` forces BLOCK and
`≥ 45` forces REVIEW, regardless of the fused score.

### Rules are data, not code

All 12 rules live in the `fraud_rules` table. `RuleFactory` (Factory pattern)
turns each row into a `RuleEvaluator` (Strategy pattern), so an admin can retune a
weight or disable a rule through the API and it takes effect on the next
transaction — no rebuild, no redeploy. This is covered by a test that disables a
rule and asserts it stops firing.

---

## Verified behaviour

Everything below was measured against the running application.

**Low-risk transfer** — established account, trusted device, daytime:
```
rule=0.0  anomaly=12.1  velocity=4.1  →  final 4.03
status: APPROVED   decision: ALLOW    funds settled
```

**High-risk transfer** — 19-day-old KYC-1 account, device trust 4, 1700km away, 03:20:
```
rule=63.0  anomaly=54.2  velocity=14.3  →  final 48.95
status: UNDER_REVIEW   decision: REVIEW   case opened
5 rules fired: UNTRUSTED_DEVICE, GEO_VELOCITY_ANOMALY, NIGHT_HIGH_VALUE,
               LOW_KYC_HIGH_VALUE, NEW_BENEFICIARY_HIGH_VAL
balance unchanged — funds move only on ALLOW
```

The generated explanation:

> *A 19-day-old account transferred 45000.00 INR via IMPS at 03:00 (overnight) to a previously unseen beneficiary from 1700km away. Concerns: Device trust score below 25; Transaction over 500km from the usual location; Large transfer between midnight and 5am. Composite risk score 48.95.*

Investigators read sentences, not score vectors.

---

## Testing

```bash
mvn test                              # 33 unit tests, fast
mvn verify                            # + 61 integration tests (H2), with coverage
mvn verify -Dtest.profiles=test,postgres   # the same suite against PostgreSQL
```

The profile is resolved at runtime by `TestProfileResolver` rather than hardcoded,
so the PostgreSQL run genuinely exercises PostgreSQL. A hardcoded
`@ActiveProfiles("test")` would have pinned every test to H2 and made the CI's
PostgreSQL job prove nothing. Both configurations pass 94/94.

**94 tests · 83% line coverage · fraud engine at 98.8%**

| Package | Line coverage |
|---|---|
| `service.fraud` | **98.8%** |
| `domain` | 100.0% |
| `controller` | 92.6% |
| `security` | 88.7% |
| `service` | 86.7% |

Unit tests (Surefire, `*Test`) run in the `test` phase; integration tests
(Failsafe, `*IT`) run in `verify`. JaCoCo merges both execution files into one report.

### What's actually covered

- **Concurrency** — 10 threads racing to overdraw a ₹10,000 account never push it
  negative, and the final balance reconciles exactly with the approved debits.
  8 threads submitting the same reference produce exactly one debit.
- **Idempotency** — duplicate references return the original result; no double-spend.
- **Settlement integrity** — a blocked or held transfer leaves both balances untouched.
- **RBAC** — analysts cannot edit rules, close cases, create users, or read the audit log.
- **Auth** — tampered tokens, refresh-token replay, user enumeration, account lockout.
- **Boundaries** — risk thresholds tested at the exact value and ±0.01 either side.
- **Validation** — negative amounts, self-transfers, insufficient funds, KYC caps,
  frozen accounts, future-dated transactions, unknown accounts, invalid enums.
- **Audit durability** — a *failed* login is still audited, because audit writes use
  `REQUIRES_NEW` and survive the rollback of the surrounding transaction.
- **Error hygiene** — no response leaks a stack trace or internal class name.

---

## Design patterns

| Pattern | Where | Why |
|---|---|---|
| **Strategy** | `RuleEvaluator` | Each rule is an interchangeable heuristic |
| **Factory** | `RuleFactory` | Builds evaluators from database rows |
| **Facade** | `RiskEngine` | One entry point over three scoring subsystems |
| **Repository** | Spring Data JPA | Persistence abstraction |
| **Dependency Injection** | Constructor injection throughout | Testable, no field injection |
| **Builder** | Lombok `@Builder` on entities and DTOs | Many optional fields |
| **Chain of Responsibility** | Servlet filter chain | Rate limit → JWT → authorization |
| **Template Method** | `IntegrationTestBase` | Shared fixture setup |

---

## API

| Endpoint | Method | Minimum role |
|---|---|---|
| `/api/v1/auth/login` · `/refresh` | POST | public |
| `/api/v1/auth/me` | GET | any |
| `/api/v1/auth/register` | POST | ADMIN |
| `/api/v1/accounts` | GET | any |
| `/api/v1/accounts` | POST | INVESTIGATOR |
| `/api/v1/accounts/{number}` | GET | any |
| `/api/v1/transactions` | POST, GET | any |
| `/api/v1/transactions/{reference}` | GET | any |
| `/api/v1/transactions/simulate` | POST | any |
| `/api/v1/rules` | GET | any |
| `/api/v1/rules` · `/{id}` | POST, PATCH, DELETE | ADMIN |
| `/api/v1/cases` · `/{id}` | GET | any |
| `/api/v1/cases/{id}` | PATCH | INVESTIGATOR |
| `/api/v1/cases/{id}/notes` | POST, GET | INVESTIGATOR / any |
| `/api/v1/dashboard` | GET | any |
| `/api/v1/audit` | GET | ADMIN |
| `/actuator/health` | GET | public |

---

## Security

- **JWT** with access/refresh separation — a refresh token is rejected where an
  access token is required, so it cannot be replayed to reach protected endpoints
- **BCrypt** at strength 12
- **RBAC** via `@PreAuthorize` on every mutating endpoint
- **Account lockout** after 5 failed attempts, for 15 minutes
- **No user enumeration** — unknown username and wrong password return identical 401s
- **Rate limiting** — sliding window per client IP
- **Parameterised queries** throughout (JPA/Hibernate)
- **No stack traces in responses** — `include-stacktrace: never`, plus a global
  handler that logs internally and returns a generic message
- **Pessimistic locking** on debited accounts; `@Version` optimistic locking on `Account`
- **Non-root container user**

---

## Database

Schema is owned by **Flyway**, never by Hibernate. `ddl-auto: validate` means the
application refuses to start if the entities and the migrations disagree.

| Table | Purpose |
|---|---|
| `users` | Identity, role, lockout state |
| `accounts` | Balance, KYC tier, daily limit, `@Version` |
| `transactions` | Unique `reference` for idempotency; indexed on (account, time) |
| `risk_assessments` | Every score component, decision, and explanation |
| `fraud_rules` | 12 configurable rules |
| `fraud_cases` | Investigation workflow |
| `case_notes` | Investigator commentary |
| `audit_log` | Append-only; no update or delete path exists |

---

## Two bugs the safety nets caught

Worth reading, because they're the strongest evidence the engineering works.

**1. `ddl-auto: validate` caught a schema mismatch at startup.**
The first boot failed with `Schema-validation: wrong column type in accounts.id —
found VARCHAR, expecting UUID`. Entities declared `UUID`, the migration declared
`VARCHAR(36)`. This is exactly why the schema is validated rather than generated:
in a payments system, silently reshaping a table is far worse than refusing to start.

**2. An integration test caught a PostgreSQL-only failure.**
The first fix used `columnDefinition = "VARCHAR(36)"`, which works on H2 but throws
`Cannot cast java.lang.String to java.util.UUID` on PostgreSQL. Running the suite
against a real PostgreSQL instance surfaced it; H2 alone never would have. The
correct fix — native `UUID` columns — is also more efficient (16 bytes rather than 36).

A third issue surfaced during testing: an invalid enum in the request body returned
**500** instead of 400, because Jackson fails before bean validation runs. Now handled
explicitly, along with data-integrity and optimistic-lock conflicts, which return 409.

---

## Configuration

Every threshold and weight is externalised. `RiskProperties` validates at startup
that the weights sum to exactly 1.0 and that the medium threshold sits below high —
a misconfiguration fails fast rather than silently skewing every decision.

```yaml
securepay:
  jwt:
    secret: ${SECUREPAY_JWT_SECRET}      # minimum 32 bytes, enforced at startup
    access-token-minutes: 60
    refresh-token-days: 7
  risk:
    threshold-high: 60.0
    threshold-medium: 30.0
    rule-escalate-high: 75.0
    rule-escalate-medium: 45.0
    weight-rules: 0.50
    weight-anomaly: 0.25
    weight-velocity: 0.25
```

---

## Project layout

```
securepay/
├── src/main/java/com/securepay/
│   ├── config/        SecurityConfig, RiskProperties, JwtProperties, DataSeeder
│   ├── controller/    6 REST controllers
│   ├── domain/        8 entities + 8 enums
│   ├── dto/           Request/response records with Bean Validation
│   ├── exception/     Global handler, typed exceptions
│   ├── repository/    8 Spring Data repositories
│   ├── security/      JwtService, JwtAuthenticationFilter, RateLimitFilter
│   └── service/       AuthService, TransactionService, CaseService, …
│       └── fraud/     RiskEngine, RuleEngine, RuleFactory, AnomalyDetector,
│                      VelocityAnalyzer, DecisionEngine
├── src/main/resources/
│   ├── db/migration/  V1__initial_schema.sql, V2__default_fraud_rules.sql
│   └── application.yml
├── src/test/java/     94 tests
├── Dockerfile
├── docker-compose.yml
└── .github/workflows/ci.yml
```

---

## Known limitations

- The rate limiter is in-memory and per-instance; a scaled deployment needs Redis.
- Anomaly detection is statistical, not learned. It is explainable but will not
  catch novel patterns a trained model might.
- Case assignment has no notification mechanism.
- No refresh-token revocation list — a stolen refresh token stays valid until expiry.
- The seeded demo data is illustrative, not a realistic fraud distribution.
