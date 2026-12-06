package com.example.waitlist.domain;

import java.util.Set;

/**
 * Immutable configuration of the single course offering this service manages.
 *
 * @param id            offering identifier (e.g. "CS201")
 * @param capacity      maximum number of enrolled learners (must be positive)
 * @param prerequisites course ids a learner must have completed; empty means none
 */
public record Offering(String id, int capacity, Set<String> prerequisites) {

    public Offering {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("offering id must not be blank");
        }
        if (capacity <= 0) {
            throw new IllegalArgumentException("capacity must be positive");
        }
        prerequisites = prerequisites == null ? Set.of() : Set.copyOf(prerequisites);
    }
}
