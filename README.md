# Course Waitlist

Enrollment, drop and FIFO waitlist promotion for **one course offering**. Java 17, Spring Boot 3.3, in-memory store, JUnit 5.

Deliverables for the AI-assisted engineering assessment:

| Deliverable | Where |
|---|---|
| Runnable code | `src/main/java` |
| Automated tests | `src/test/java` |
| Design specification | [`docs/DESIGN.md`](docs/DESIGN.md) |
| AI prompt and use record | [`docs/AI_USE_RECORD.md`](docs/AI_USE_RECORD.md) |
| Limitations and follow-up risks | [`docs/LIMITATIONS.md`](docs/LIMITATIONS.md) |

## Prerequisites

- JDK 17 or newer
- Maven 3.9+

## Run the tests

```bash
mvn test
```

No Maven installed? Either:

- Push the repo to GitHub: `.github/workflows/test.yml` runs `mvn -B test` on every push (see the repo's **Actions** tab).
- Open the project in IntelliJ IDEA (bundles Maven) and run the tests from the IDE, or install Maven (`brew install maven`, `sudo apt install maven`, or `sdk install maven`).

Test classes:

- `EnrollmentServiceTest` – capacity, full capacity, duplicates, FIFO promotion, prerequisite failure (reject at enroll, skip-and-retain at promotion), invalid and repeated drops. Invariants are checked after most scenarios.
- `EnrollmentServiceConcurrencyTest` – start-gated threads; asserts final state only. Each scenario is repeated 10 times.
- `EnrollmentControllerTest` – MockMvc checks of HTTP status mapping.

## Run the service

```bash
mvn spring-boot:run
```

The offering is configured in `src/main/resources/application.properties` (default: `CS201`, capacity 2, prerequisite `CS101`).

```bash
# register learners (their completed courses)
curl -X PUT localhost:8080/learners/alice -H 'Content-Type: application/json' -d '{"completedCourses":["CS101"]}'
curl -X PUT localhost:8080/learners/bob   -H 'Content-Type: application/json' -d '{"completedCourses":["CS101"]}'
curl -X PUT localhost:8080/learners/carol -H 'Content-Type: application/json' -d '{"completedCourses":["CS101"]}'

# enroll (201 enrolled, 202 waitlisted, 409 duplicate, 422 prerequisite not met, 404 unknown learner)
curl -X POST localhost:8080/offerings/CS201/enrollments -H 'Content-Type: application/json' -d '{"learnerId":"alice"}'
curl -X POST localhost:8080/offerings/CS201/enrollments -H 'Content-Type: application/json' -d '{"learnerId":"bob"}'
curl -X POST localhost:8080/offerings/CS201/enrollments -H 'Content-Type: application/json' -d '{"learnerId":"carol"}'   # waitlisted

# drop alice -> carol is promoted
curl -X DELETE localhost:8080/offerings/CS201/enrollments/alice

# inspect state
curl localhost:8080/offerings/CS201
```

## Policy in one paragraph

A learner is eligible when they have completed **all** prerequisite course ids. An ineligible learner is **rejected** at enroll time and never joins the waitlist. If a waiting learner **loses** eligibility (their record is replaced), they are **skipped but keep their queue position** when a seat opens, and the next eligible learner is promoted. See `docs/DESIGN.md`.
