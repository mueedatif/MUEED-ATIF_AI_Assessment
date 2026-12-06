# Limitations and Follow-up Risks

Within the scope of this exercise:

1. **In-memory state** – everything is lost on restart. A real version needs a database with a unique constraint on (offering, learner) and a transactional drop-and-promote.
2. **Single-JVM locking** – one `ReentrantLock` protects one service instance. Running two instances would break the invariants. Follow-up: row locks or optimistic versioning on a shared store, and per-offering locks.
3. **Serialized throughput** – every operation takes the same lock. Fine for one offering; a bottleneck at registration-day load across many offerings.
4. **Skip-and-retain scan cost** – promotion walks the queue from the head, so many retained ineligible learners make a drop O(n). A secondary index of eligible waiters would fix it.
5. **Static, self-reported learner records** – learner completions come from `PUT /learners/{id}` with no authentication or source of truth. Anyone who can call the API can change a record.
6. **No waitlist leave or position query** – a waitlisted learner cannot withdraw, and dropping them returns `NOT_ENROLLED`. Follow-up: `DELETE` of a waitlist entry plus a position endpoint.
7. **No notifications** – a promoted learner is not told; the promotion appears only in the drop response and the snapshot.
8. **Revoked credits after enrollment** – an already-enrolled learner whose record later loses a prerequisite stays enrolled (invariant 4 is "eligible when enrolled"). Whether to evict is a policy decision left open.
9. **Unverified in the authoring sandbox** – see `docs/AI_USE_RECORD.md` for exactly what was and was not run before submission.
