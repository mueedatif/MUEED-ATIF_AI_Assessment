package com.example.waitlist.domain;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Enrollment, drop and FIFO waitlist promotion for ONE course offering.
 *
 * <h2>Invariants (hold whenever the lock is not held)</h2>
 * <ol>
 *   <li>{@code enrolled.size() <= capacity}</li>
 *   <li>A learner is in at most one of {@code enrolled} and {@code waitlist}</li>
 *   <li>The waitlist has no duplicates and keeps join order (FIFO)</li>
 *   <li>Every enrolled learner was eligible when enrolled</li>
 *   <li>If a seat is free, no <em>eligible</em> learner is waiting</li>
 * </ol>
 *
 * <h2>Policies</h2>
 * <ul>
 *   <li>Eligibility = learner has completed ALL prerequisite course ids.</li>
 *   <li>Ineligible at enroll time: rejected (PREREQUISITE_NOT_MET), never waitlisted.</li>
 *   <li>Ineligible at promotion time (eligibility was lost after joining): SKIPPED but
 *       RETAINED at its original queue position; the next eligible learner is promoted.</li>
 * </ul>
 *
 * <h2>Concurrency</h2>
 * Every public method takes one {@link ReentrantLock}, so check-then-act sequences
 * (capacity check + add, remove + promote) are atomic.
 */
public class EnrollmentService {

    private final Offering offering;
    private final ReentrantLock lock = new ReentrantLock();

    /** learnerId -> completed course ids. Learners must be registered before enrolling. */
    private final Map<String, Set<String>> learners = new HashMap<>();
    private final LinkedHashSet<String> enrolled = new LinkedHashSet<>();
    /** Insertion-ordered set: FIFO order + O(1) membership + no duplicates. */
    private final LinkedHashSet<String> waitlist = new LinkedHashSet<>();

    public EnrollmentService(Offering offering) {
        this.offering = offering;
    }

    public Offering offering() {
        return offering;
    }

    /**
     * Create or replace a learner's completed-course record. Replacing a record can make a
     * waiting learner eligible (so a free seat may be filled) or ineligible (so they will be
     * skipped on promotion).
     */
    public void registerLearner(String learnerId, Set<String> completedCourses) {
        requireId(learnerId);
        lock.lock();
        try {
            learners.put(learnerId, completedCourses == null ? Set.of() : Set.copyOf(completedCourses));
            promoteWhileSeatsFree();
        } finally {
            lock.unlock();
        }
    }

    public EnrollResult enroll(String learnerId) {
        requireId(learnerId);
        lock.lock();
        try {
            if (!learners.containsKey(learnerId)) {
                return EnrollResult.of(EnrollStatus.UNKNOWN_LEARNER, "Learner is not registered: " + learnerId);
            }
            if (enrolled.contains(learnerId)) {
                return EnrollResult.of(EnrollStatus.ALREADY_ENROLLED, "Learner is already enrolled");
            }
            if (waitlist.contains(learnerId)) {
                return new EnrollResult(EnrollStatus.ALREADY_WAITLISTED,
                        "Learner is already on the waitlist", positionOf(learnerId));
            }
            if (!isEligible(learnerId)) {
                return EnrollResult.of(EnrollStatus.PREREQUISITE_NOT_MET,
                        "Learner has not completed prerequisites " + offering.prerequisites());
            }
            if (enrolled.size() < offering.capacity()) {
                enrolled.add(learnerId);
                return EnrollResult.of(EnrollStatus.ENROLLED, "Enrolled");
            }
            waitlist.add(learnerId);
            return new EnrollResult(EnrollStatus.WAITLISTED, "Course is full; added to waitlist",
                    waitlist.size());
        } finally {
            lock.unlock();
        }
    }

    public DropResult drop(String learnerId) {
        requireId(learnerId);
        lock.lock();
        try {
            if (!learners.containsKey(learnerId)) {
                return DropResult.of(DropStatus.UNKNOWN_LEARNER, "Learner is not registered: " + learnerId);
            }
            if (!enrolled.remove(learnerId)) {
                return DropResult.of(DropStatus.NOT_ENROLLED, "Learner is not enrolled");
            }
            List<String> promoted = promoteWhileSeatsFree();
            return new DropResult(DropStatus.DROPPED, "Dropped", promoted);
        } finally {
            lock.unlock();
        }
    }

    public OfferingSnapshot snapshot() {
        lock.lock();
        try {
            return new OfferingSnapshot(offering.id(), offering.capacity(),
                    new ArrayList<>(enrolled), new ArrayList<>(waitlist));
        } finally {
            lock.unlock();
        }
    }

    // ---- internals: callers MUST hold the lock ----

    /**
     * Fill free seats from the head of the queue. Ineligible learners are skipped and keep
     * their position (the iterator only removes the learner it promotes).
     */
    private List<String> promoteWhileSeatsFree() {
        List<String> promoted = new ArrayList<>();
        Iterator<String> it = waitlist.iterator();
        while (enrolled.size() < offering.capacity() && it.hasNext()) {
            String candidate = it.next();
            if (isEligible(candidate)) {
                it.remove();
                enrolled.add(candidate);
                promoted.add(candidate);
            }
        }
        return promoted;
    }

    private boolean isEligible(String learnerId) {
        Set<String> completed = learners.getOrDefault(learnerId, Set.of());
        return completed.containsAll(offering.prerequisites());
    }

    private int positionOf(String learnerId) {
        int pos = 1;
        for (String id : waitlist) {
            if (id.equals(learnerId)) {
                return pos;
            }
            pos++;
        }
        return 0;
    }

    private static void requireId(String learnerId) {
        if (learnerId == null || learnerId.isBlank()) {
            throw new IllegalArgumentException("learnerId must not be blank");
        }
    }
}
