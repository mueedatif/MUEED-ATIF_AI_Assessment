package com.example.waitlist.domain;

import java.util.List;

/**
 * @param status   what happened
 * @param message  human readable explanation
 * @param promoted learner ids promoted from the waitlist as a consequence, in promotion order
 */
public record DropResult(DropStatus status, String message, List<String> promoted) {

    public DropResult {
        promoted = List.copyOf(promoted);
    }

    static DropResult of(DropStatus status, String message) {
        return new DropResult(status, message, List.of());
    }
}
