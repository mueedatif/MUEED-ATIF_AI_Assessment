package com.example.waitlist.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

class EnrollmentServiceTest {

    private static final Set<String> QUALIFIED = Set.of("CS101");
    private static final Set<String> UNQUALIFIED = Set.of();

    private EnrollmentService service;
    private final Map<String, Set<String>> completed = new HashMap<>();

    @BeforeEach
    void setUp() {
        service = new EnrollmentService(new Offering("CS201", 2, Set.of("CS101")));
        completed.clear();
    }

    private void learner(String id, Set<String> courses) {
        service.registerLearner(id, courses);
        completed.put(id, courses);
    }

    private void eligible(String... ids) {
        for (String id : ids) {
            learner(id, QUALIFIED);
        }
    }

    private void check() {
        Invariants.assertHold(service, completed);
    }

    @Nested
    @DisplayName("capacity available")
    class CapacityAvailable {
        @Test
        void enrollsWhenSeatsRemain() {
            eligible("a", "b");
            assertThat(service.enroll("a").status()).isEqualTo(EnrollStatus.ENROLLED);
            assertThat(service.enroll("b").status()).isEqualTo(EnrollStatus.ENROLLED);
            assertThat(service.snapshot().enrolled()).containsExactly("a", "b");
            assertThat(service.snapshot().waitlist()).isEmpty();
            check();
        }

        @Test
        void unknownLearnerIsRejected() {
            assertThat(service.enroll("ghost").status()).isEqualTo(EnrollStatus.UNKNOWN_LEARNER);
            assertThat(service.snapshot().enrolled()).isEmpty();
        }
    }

    @Nested
    @DisplayName("full capacity")
    class FullCapacity {
        @Test
        void eligibleLearnerJoinsWaitlistInOrder() {
            eligible("a", "b", "c", "d");
            service.enroll("a");
            service.enroll("b");
            EnrollResult c = service.enroll("c");
            EnrollResult d = service.enroll("d");

            assertThat(c.status()).isEqualTo(EnrollStatus.WAITLISTED);
            assertThat(c.waitlistPosition()).isEqualTo(1);
            assertThat(d.waitlistPosition()).isEqualTo(2);
            assertThat(service.snapshot().enrolled()).containsExactly("a", "b");
            assertThat(service.snapshot().waitlist()).containsExactly("c", "d");
            check();
        }
    }

    @Nested
    @DisplayName("duplicate requests")
    class Duplicates {
        @Test
        void duplicateEnrollDoesNotCreateSecondRecord() {
            eligible("a");
            service.enroll("a");
            EnrollResult again = service.enroll("a");

            assertThat(again.status()).isEqualTo(EnrollStatus.ALREADY_ENROLLED);
            assertThat(service.snapshot().enrolled()).containsExactly("a");
            check();
        }

        @Test
        void duplicateWaitlistJoinKeepsOriginalPosition() {
            eligible("a", "b", "c", "d");
            service.enroll("a");
            service.enroll("b");
            service.enroll("c");
            service.enroll("d");

            EnrollResult again = service.enroll("c");

            assertThat(again.status()).isEqualTo(EnrollStatus.ALREADY_WAITLISTED);
            assertThat(again.waitlistPosition()).isEqualTo(1);
            assertThat(service.snapshot().waitlist()).containsExactly("c", "d");
            check();
        }
    }

    @Nested
    @DisplayName("FIFO promotion")
    class FifoPromotion {
        @Test
        void dropPromotesEarliestWaitlisted() {
            eligible("a", "b", "c", "d");
            service.enroll("a");
            service.enroll("b");
            service.enroll("c");
            service.enroll("d");

            DropResult drop = service.drop("a");

            assertThat(drop.status()).isEqualTo(DropStatus.DROPPED);
            assertThat(drop.promoted()).containsExactly("c");
            assertThat(service.snapshot().enrolled()).containsExactlyInAnyOrder("b", "c");
            assertThat(service.snapshot().waitlist()).containsExactly("d");
            check();
        }

        @Test
        void successiveDropsPromoteInJoinOrder() {
            eligible("a", "b", "c", "d", "e");
            List.of("a", "b", "c", "d", "e").forEach(service::enroll);

            assertThat(service.drop("a").promoted()).containsExactly("c");
            assertThat(service.drop("b").promoted()).containsExactly("d");
            assertThat(service.drop("c").promoted()).containsExactly("e");
            assertThat(service.snapshot().enrolled()).containsExactlyInAnyOrder("d", "e");
            assertThat(service.snapshot().waitlist()).isEmpty();
            check();
        }

        @Test
        void dropWithEmptyWaitlistJustFreesSeat() {
            eligible("a", "b");
            service.enroll("a");
            DropResult drop = service.drop("a");

            assertThat(drop.promoted()).isEmpty();
            assertThat(service.snapshot().enrolled()).isEmpty();
            // seat is genuinely reusable
            assertThat(service.enroll("b").status()).isEqualTo(EnrollStatus.ENROLLED);
            check();
        }
    }

    @Nested
    @DisplayName("prerequisite failure")
    class Prerequisites {
        @Test
        void ineligibleLearnerIsNotEnrolledWhenSeatsFree() {
            learner("x", UNQUALIFIED);
            EnrollResult r = service.enroll("x");

            assertThat(r.status()).isEqualTo(EnrollStatus.PREREQUISITE_NOT_MET);
            assertThat(service.snapshot().enrolled()).isEmpty();
            check();
        }

        @Test
        void ineligibleLearnerIsNotWaitlistedWhenFull() {
            eligible("a", "b");
            learner("x", UNQUALIFIED);
            service.enroll("a");
            service.enroll("b");

            EnrollResult r = service.enroll("x");

            assertThat(r.status()).isEqualTo(EnrollStatus.PREREQUISITE_NOT_MET);
            assertThat(service.snapshot().waitlist()).isEmpty();
            check();
        }

        @Test
        void learnerMissingOnlyOneOfSeveralPrerequisitesIsIneligible() {
            service = new EnrollmentService(new Offering("CS301", 2, Set.of("CS101", "CS201")));
            service.registerLearner("p", Set.of("CS101"));

            assertThat(service.enroll("p").status()).isEqualTo(EnrollStatus.PREREQUISITE_NOT_MET);
        }

        @Test
        void waitlistedLearnerWhoLosesEligibilityIsSkippedButRetained() {
            eligible("a", "b", "c", "d", "e");
            List.of("a", "b", "c", "d", "e").forEach(service::enroll);
            // waitlist is [c, d, e]; c's credit is revoked while waiting
            learner("c", UNQUALIFIED);

            DropResult drop = service.drop("a");

            // c is skipped, d (next eligible) gets the seat, c keeps its place at the head
            assertThat(drop.promoted()).containsExactly("d");
            assertThat(service.snapshot().enrolled()).containsExactlyInAnyOrder("b", "d");
            assertThat(service.snapshot().waitlist()).containsExactly("c", "e");
        }

        @Test
        void retainedLearnerIsPromotedLaterOnceEligibleAgain() {
            eligible("a", "b", "c", "d");
            List.of("a", "b", "c", "d").forEach(service::enroll);
            learner("c", UNQUALIFIED);
            service.drop("a"); // d promoted, c retained
            // c regains eligibility while a seat is still occupied -> no change
            learner("c", QUALIFIED);
            assertThat(service.snapshot().waitlist()).containsExactly("c");

            // next seat opening goes to c
            DropResult drop = service.drop("b");
            assertThat(drop.promoted()).containsExactly("c");
            check();
        }

        @Test
        void regainingEligibilityWithFreeSeatPromotesImmediately() {
            eligible("a", "b", "c");
            List.of("a", "b", "c").forEach(service::enroll); // c waitlisted
            learner("c", UNQUALIFIED);
            service.drop("a"); // nobody eligible; seat stays free, c retained
            assertThat(service.snapshot().enrolled()).containsExactly("b");
            assertThat(service.snapshot().waitlist()).containsExactly("c");

            learner("c", QUALIFIED); // now eligible with a free seat

            assertThat(service.snapshot().enrolled()).containsExactlyInAnyOrder("b", "c");
            assertThat(service.snapshot().waitlist()).isEmpty();
            check();
        }
    }

    @Nested
    @DisplayName("invalid or repeated drops")
    class InvalidDrops {
        @Test
        void unknownLearnerDrop() {
            eligible("a");
            service.enroll("a");

            DropResult r = service.drop("ghost");

            assertThat(r.status()).isEqualTo(DropStatus.UNKNOWN_LEARNER);
            assertThat(service.snapshot().enrolled()).containsExactly("a");
        }

        @Test
        void neverEnrolledLearnerDrop() {
            eligible("a", "b");
            service.enroll("a");

            DropResult r = service.drop("b");

            assertThat(r.status()).isEqualTo(DropStatus.NOT_ENROLLED);
            assertThat(service.snapshot().enrolled()).containsExactly("a");
            check();
        }

        @Test
        void repeatedDropDoesNotPromoteTwice() {
            eligible("a", "b", "c", "d");
            List.of("a", "b", "c", "d").forEach(service::enroll);

            assertThat(service.drop("a").status()).isEqualTo(DropStatus.DROPPED);
            DropResult second = service.drop("a");

            assertThat(second.status()).isEqualTo(DropStatus.NOT_ENROLLED);
            assertThat(second.promoted()).isEmpty();
            assertThat(service.snapshot().enrolled()).containsExactlyInAnyOrder("b", "c");
            assertThat(service.snapshot().waitlist()).containsExactly("d");
            check();
        }

        @Test
        void droppingAWaitlistedLearnerIsRejectedAndLeavesQueueIntact() {
            eligible("a", "b", "c");
            List.of("a", "b", "c").forEach(service::enroll);

            assertThat(service.drop("c").status()).isEqualTo(DropStatus.NOT_ENROLLED);
            assertThat(service.snapshot().waitlist()).containsExactly("c");
            check();
        }

        @Test
        void blankIdsAreRejected() {
            assertThatThrownBy(() -> service.enroll(" ")).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> service.drop(null)).isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Test
    void offeringRejectsNonPositiveCapacity() {
        assertThatThrownBy(() -> new Offering("X", 0, Set.of()))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
