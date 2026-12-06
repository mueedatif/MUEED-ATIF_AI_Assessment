
package com.example.waitlist.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.Collections;

final class Invariants {

    private Invariants() {}

    static void assertHold(
            EnrollmentService service,
            Map<String, Set<String>> completed) {

        OfferingSnapshot s = service.snapshot();
        Offering offering = service.offering();

        // 1. Capacity constraint
        assertThat(s.enrolled().size())
                .as("enrolled <= capacity")
                .isLessThanOrEqualTo(offering.capacity());

        // 2. Enrolled and waitlisted learners must be disjoint
        assertThat(Collections.disjoint(
                s.enrolled(), s.waitlist()))
                .as("enrolled and waitlist disjoint")
                .isTrue();

        // 3. No duplicate enrolled learners
        assertThat(new HashSet<>(s.enrolled()))
                .as("no duplicate enrolled")
                .hasSameSizeAs(s.enrolled());

        // 4. No duplicate waitlisted learners
        assertThat(new HashSet<>(s.waitlist()))
                .as("no duplicate waitlisted")
                .hasSameSizeAs(s.waitlist());

        // 5. Enrolled learners must satisfy prerequisites
        for (String id : s.enrolled()) {
            assertThat(completed.get(id))
                    .as("enrolled learner eligible: " + id)
                    .containsAll(offering.prerequisites());
        }

        // 6. No eligible learner should wait while a seat is free
        if (s.enrolled().size() < offering.capacity()) {
            for (String id : s.waitlist()) {
                assertThat(completed.get(id).containsAll(
                        offering.prerequisites()))
                        .as("seat free but eligible learner waiting: " + id)
                        .isFalse();
            }
        }
    }
}
