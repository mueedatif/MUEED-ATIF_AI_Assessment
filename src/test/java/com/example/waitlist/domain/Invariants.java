package com.example.waitlist.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Shared assertions for the invariants documented on {@link EnrollmentService}. */
final class Invariants {

    private Invariants() {}

    /**
     * @param completed learnerId -> completed courses, for every learner known to the test
     */
    static void assertHold(EnrollmentService service, Map<String, Set<String>> completed) {
        OfferingSnapshot s = service.snapshot();
        Offering offering = service.offering();

        // 1. capacity
        assertThat(s.enrolled().size()).as("enrolled <= capacity").isLessThanOrEqualTo(offering.capacity());
        // 2. disjoint
        assertThat(s.enrolled()).as("enrolled and waitlist disjoint").doesNotContainAnyElementsOf(s.waitlist());
        // 3. no duplicates
        assertThat(new HashSet<>(s.enrolled())).as("no duplicate enrolled").hasSameSizeAs(s.enrolled());
        assertThat(new HashSet<>(s.waitlist())).as("no duplicate waitlisted").hasSameSizeAs(s.waitlist());
        // 4. enrolled learners are eligible (test data never revokes credits after enrollment
        //    unless the test says so; those tests assert explicitly instead of calling this)
        for (String id : s.enrolled()) {
            assertThat(completed.get(id)).as("enrolled learner eligible: " + id)
                    .containsAll(offering.prerequisites());
        }
        // 5. no free seat while an eligible learner waits
        if (s.enrolled().size() < offering.capacity()) {
            for (String id : s.waitlist()) {
                assertThat(completed.get(id).containsAll(offering.prerequisites()))
                        .as("seat free but eligible learner waiting: " + id).isFalse();
            }
        }
    }
}
