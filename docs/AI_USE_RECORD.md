# AI Prompt and Use Record

AI tool: Claude (chat assistant with file and shell tools).
Contact details from the candidate's resume were pasted into the chat to pick a tech stack; they are deliberately **not** reproduced here and no secrets were used in any prompt.

Legend: **Accepted** = used as produced. **Edited** = used after changes. **Not included** = considered and deliberately left out.

## 1. Prompts and outcomes

### P1 – Planning
**Prompt (summary):** Act as a senior software engineer. Using my resume (Java / Spring Boot / Kafka / Cassandra / AWS background) and the assessment PDF, give me a plan to create the assessment first.

**Response (summary):** A plan covering stack (Java 17, Spring Boot, in-memory store, JUnit 5), stated assumptions, five invariants, a test matrix, an API sketch, a time plan, and a risk list.

| Suggestion | Decision | Notes |
|---|---|---|
| Java 17 + Spring Boot + in-memory store | Accepted | Matches the resume stack and the brief's fallback. |
| Framework-free `EnrollmentService` with a thin controller | Accepted | `domain/EnrollmentService.java`, `api/EnrollmentController.java` |
| Single lock around all mutations | Accepted | `ReentrantLock`; see DESIGN.md §7 |
| Waitlist as `LinkedList` plus a set | **Edited** | Replaced by one `LinkedHashSet` (order + uniqueness + O(1) membership). |
| Sealed result types | **Edited** | Implemented as enums plus records. |
| Ineligible at enroll: reject; ineligible at promotion: skip and retain | Accepted | Applied in service, tests, DESIGN.md and README. |
| Configurable policy engine | Not included | Out of scope per the brief. |
| `ConcurrentHashMap`-only approach | Not included | Does not make drop-and-promote atomic. |
| Waitlist-leave endpoint, notifications | Not included | Out of scope; listed in LIMITATIONS.md. |

### P2 – Build the project
**Prompt (summary):** Build the whole project, run the tests, and publish it to my GitHub profile to share with the team.

**Response (summary):** Generated the Maven project, service, controller, tests and docs.

| Output | Decision | Notes |
|---|---|---|
| Domain model and service | Accepted after review | Re-read against the invariants; `registerLearner` also runs a promotion pass so invariant 5 survives record updates (an addition to the P1 plan). |
| Unit test matrix (`EnrollmentServiceTest`) | Accepted after review | Covers every area in acceptance criterion 6. |
| Concurrency tests | Accepted after review | Final-state assertions only, start-gated threads, 10 repetitions. |
| Controller tests (`MockMvc`) | Accepted after review | Status mapping only. |
| A test named `sanityCheckHelperActuallyDetectsViolations` | **Rejected** | On review it asserted nothing meaningful (it passed trivially), so it was deleted instead of keeping a misleading test. |

## 2. Verification evidence

| Check | Result |
|---|---|
| Core domain compiled with `javac --release 17` (no Spring needed) | Passed |
| Throwaway plain-Java smoke harness against the domain classes (capacity, FIFO, duplicates, prerequisite reject, skip-and-retain, repeated drops, regained-eligibility promotion, 50 repetitions of concurrent enroll and racing-drop scenarios) | 1225 checks, 0 failures |
| `mvn test` (JUnit 5, MockMvc, Spring context) | **Not run in the authoring sandbox**: the sandbox blocked access to Maven Central (HTTP 403 from its egress proxy), so dependencies could not be downloaded. The JUnit and Spring test classes are therefore **uncompiled and unexecuted** as of this record. |

## 3. To complete before you submit (these must be your own results)

1. Run `mvn test` locally and paste the summary line here: `__________`. Fix any compile or test failures before submitting.
2. Mutation checks – temporarily break the code, confirm tests fail, then revert:
   - Remove the `lock.lock()` / `unlock()` calls in `enroll` and `drop` → the concurrency tests should fail.
   - In `promoteWhileSeatsFree`, promote without the `isEligible` check → the skip-and-retain tests should fail.
   - Change `enrolled.size() < offering.capacity()` to `<=` in `enroll` → capacity tests should fail.
   Record which tests failed for each: `__________`.
3. Write your own review notes: what you read line by line, what you would change, and anything you disagree with in the AI output: `__________`.
