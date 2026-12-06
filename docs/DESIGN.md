# Design Specification – Course Waitlist

## 1. Scope and service boundary

In scope: enrollment, drop and FIFO waitlist promotion for **one** course offering.
Out of scope: frontend, catalog, payments, identity, multi-term registration, deployment, a database, a configurable policy engine.

```
HTTP  ->  EnrollmentController  ->  EnrollmentService (all rules, one lock)  ->  in-memory state
          (validation, status        enrolled / waitlist / learner records
           mapping only)
```

The controller holds no business logic. `EnrollmentService` has no framework dependency, so it can be tested directly.

## 2. Data model (in memory)

| Item | Type | Notes |
|---|---|---|
| `Offering` | immutable record `(id, capacity, prerequisites)` | configured via `course.offering.*` properties |
| learner records | `Map<learnerId, Set<completedCourseId>>` | needed only to evaluate prerequisites |
| `enrolled` | `LinkedHashSet<String>` | no duplicates, O(1) membership |
| `waitlist` | `LinkedHashSet<String>` | insertion order = FIFO, O(1) membership, no duplicates |

## 3. API

| Method and path | Purpose | Success | Failure |
|---|---|---|---|
| `PUT /learners/{id}` body `{completedCourses:[...]}` | create or replace a learner record | 204 | |
| `POST /offerings/{offeringId}/enrollments` body `{learnerId}` | enroll or join waitlist | 201 `ENROLLED`, 202 `WAITLISTED` (with position) | 409 `ALREADY_ENROLLED` / `ALREADY_WAITLISTED`, 422 `PREREQUISITE_NOT_MET`, 404 `UNKNOWN_LEARNER`, 400 blank id |
| `DELETE /offerings/{offeringId}/enrollments/{learnerId}` | drop and promote | 200 `DROPPED` (+ `promoted` list) | 409 `NOT_ENROLLED`, 404 `UNKNOWN_LEARNER` |
| `GET /offerings/{offeringId}` | consistent snapshot | 200 | |

An unknown `offeringId` returns 404 `UNKNOWN_OFFERING`. Expected failures are returned as typed results; only programmer errors (blank ids) throw.

## 4. Invariants

These hold whenever the lock is not held, and `Invariants.assertHold` in the tests checks them.

1. `enrolled.size() <= capacity`.
2. A learner is in at most one of `enrolled` and `waitlist`.
3. Neither collection has duplicates; the waitlist keeps join order.
4. Every enrolled learner was eligible when enrolled.
5. If a seat is free, no **eligible** learner is waiting.

## 5. Prerequisite and waitlist assumptions

- **Eligibility:** the learner has completed *all* of the offering's prerequisite course ids (a plain set check). No prerequisites means everyone is eligible.
- **Ineligible at enroll time:** rejected with `PREREQUISITE_NOT_MET`. They are never added to the waitlist, whether or not seats are free.
- **Ineligible at promotion time:** this can only happen when a waiting learner's record was replaced after they joined (for example, a credit was revoked). Policy: **skip and retain**. The learner stays at their original position and the next eligible learner is promoted. This preserves their place if they become eligible again, and later promotions still follow FIFO among eligible learners.
- **Record updates:** replacing a learner's record triggers a promotion pass, so a waiting learner who becomes eligible while a seat is free is promoted immediately (this keeps invariant 5 true).
- **Repeated or duplicate requests:** no state change; the result says what already holds.
- **Dropping a waitlisted learner:** returns `NOT_ENROLLED` and leaves the queue untouched. Leaving the waitlist is not in the required scope.

## 6. Promotion rule

After a successful drop (and after any record update), while `enrolled.size() < capacity`: walk the waitlist from the head; promote the first eligible learner; ineligible learners are passed over without being removed. Several seats opening at once (not possible through the public API today, but possible after record updates) are filled in one pass.

## 7. Concurrency approach

One `ReentrantLock` guards every public operation. This makes each check-then-act sequence atomic: "capacity check + add" on enroll, and "remove + promote" on drop. Two racing drops of the same learner therefore produce exactly one `DROPPED`, and a seat can never be promoted twice.

Trade-offs:
- Simple and demonstrably correct for one offering; throughput is serialized per service instance.
- Only protects a single JVM. Scaling out needs per-offering locks and a shared store using row locks (`SELECT ... FOR UPDATE`) or optimistic versioning.

## 8. Persistence

None. State is in memory and lost on restart, as the assessment permits for the fallback prototype.

## 9. Key trade-offs

- `LinkedHashSet` for the waitlist instead of a list plus a set: one structure keeps order, uniqueness and O(1) membership. Promotion scans from the head, which is O(n) in the worst case when many ineligible learners are retained; acceptable at this scale.
- Enum results plus HTTP mapping in the controller, rather than exceptions, so every outcome is explicit and testable.
