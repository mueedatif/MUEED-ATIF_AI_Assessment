package com.example.waitlist.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.RepeatedTest;

/**
 * Concurrency tests assert on FINAL STATE only (never on timing). A start gate releases all
 * threads at once to maximise interleaving.
 */
class EnrollmentServiceConcurrencyTest {

    private static final int CAPACITY = 5;

    private final Map<String, Set<String>> completed = new HashMap<>();

    private EnrollmentService newService() {
        return new EnrollmentService(new Offering("CS201", CAPACITY, Set.of("CS101")));
    }

    private void register(EnrollmentService service, int count) {
        for (int i = 0; i < count; i++) {
            String id = "L" + i;
            service.registerLearner(id, Set.of("CS101"));
            completed.put(id, Set.of("CS101"));
        }
    }

    private static <T> List<T> runConcurrently(List<Callable<T>> tasks) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(tasks.size());
        CountDownLatch ready = new CountDownLatch(tasks.size());
        CountDownLatch go = new CountDownLatch(1);
        try {
            List<Future<T>> futures = new ArrayList<>();
            for (Callable<T> task : tasks) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    go.await();
                    return task.call();
                }));
            }
            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            go.countDown();
            List<T> results = new ArrayList<>();
            for (Future<T> f : futures) {
                results.add(f.get(20, TimeUnit.SECONDS));
            }
            return results;
        } finally {
            pool.shutdownNow();
        }
    }

    @RepeatedTest(10)
    void concurrentEnrollsNeverExceedCapacity() throws Exception {
        EnrollmentService service = newService();
        int learners = 60;
        register(service, learners);

        List<Callable<EnrollResult>> tasks = new ArrayList<>();
        for (int i = 0; i < learners; i++) {
            String id = "L" + i;
            tasks.add(() -> service.enroll(id));
        }
        List<EnrollResult> results = runConcurrently(tasks);

        assertThat(results).filteredOn(r -> r.status() == EnrollStatus.ENROLLED).hasSize(CAPACITY);
        assertThat(results).filteredOn(r -> r.status() == EnrollStatus.WAITLISTED)
                .hasSize(learners - CAPACITY);
        assertThat(service.snapshot().enrolled()).hasSize(CAPACITY);
        assertThat(service.snapshot().waitlist()).hasSize(learners - CAPACITY);
        Invariants.assertHold(service, completed);
    }

    @RepeatedTest(10)
    void concurrentDuplicateRequestsFromOneLearnerCreateOneRecord() throws Exception {
        EnrollmentService service = newService();
        register(service, 1);

        List<Callable<EnrollResult>> tasks = new ArrayList<>();
        for (int i = 0; i < 30; i++) {
            tasks.add(() -> service.enroll("L0"));
        }
        List<EnrollResult> results = runConcurrently(tasks);

        assertThat(results).filteredOn(r -> r.status() == EnrollStatus.ENROLLED).hasSize(1);
        assertThat(results).filteredOn(r -> r.status() == EnrollStatus.ALREADY_ENROLLED).hasSize(29);
        assertThat(service.snapshot().enrolled()).containsExactly("L0");
        Invariants.assertHold(service, completed);
    }

    @RepeatedTest(10)
    void concurrentDropsPromoteEachWaitlistedLearnerExactlyOnce() throws Exception {
        EnrollmentService service = newService();
        int learners = 20;
        register(service, learners);
        for (int i = 0; i < learners; i++) {
            service.enroll("L" + i); // L0..L4 enrolled, L5..L19 waitlisted in order
        }
        List<String> initiallyEnrolled = service.snapshot().enrolled();

        List<Callable<DropResult>> tasks = new ArrayList<>();
        for (String id : initiallyEnrolled) {
            // two racing drops per learner: exactly one may succeed
            tasks.add(() -> service.drop(id));
            tasks.add(() -> service.drop(id));
        }
        List<DropResult> results = runConcurrently(tasks);

        assertThat(results).filteredOn(r -> r.status() == DropStatus.DROPPED).hasSize(CAPACITY);
        assertThat(results).filteredOn(r -> r.status() == DropStatus.NOT_ENROLLED).hasSize(CAPACITY);

        List<String> allPromoted = results.stream().flatMap(r -> r.promoted().stream()).toList();
        assertThat(allPromoted).doesNotHaveDuplicates().hasSize(CAPACITY);
        // FIFO: the first five waitlisted learners are exactly the ones promoted
        assertThat(allPromoted).containsExactlyInAnyOrder("L5", "L6", "L7", "L8", "L9");
        assertThat(service.snapshot().enrolled()).containsExactlyInAnyOrder("L5", "L6", "L7", "L8", "L9");
        assertThat(service.snapshot().waitlist()).hasSize(learners - 2 * CAPACITY);
        Invariants.assertHold(service, completed);
    }

    @RepeatedTest(10)
    void mixedConcurrentEnrollAndDropKeepInvariants() throws Exception {
        EnrollmentService service = newService();
        int learners = 40;
        register(service, learners);
        for (int i = 0; i < CAPACITY; i++) {
            service.enroll("L" + i);
        }

        List<Callable<Object>> tasks = new ArrayList<>();
        for (int i = CAPACITY; i < learners; i++) {
            String id = "L" + i;
            tasks.add(() -> service.enroll(id));
        }
        for (int i = 0; i < CAPACITY; i++) {
            String id = "L" + i;
            tasks.add(() -> service.drop(id));
        }
        runConcurrently(tasks);

        OfferingSnapshot s = service.snapshot();
        // all 5 original seats were dropped; 35 newcomers compete for 5 seats
        assertThat(s.enrolled()).hasSize(CAPACITY);
        assertThat(s.enrolled().size() + s.waitlist().size()).isEqualTo(learners - CAPACITY);
        assertThat(s.enrolled()).doesNotContain("L0", "L1", "L2", "L3", "L4");
        Invariants.assertHold(service, completed);
    }
}
