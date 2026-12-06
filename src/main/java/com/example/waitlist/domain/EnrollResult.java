package com.example.waitlist.domain;

/**
 * @param status          what happened
 * @param message         human readable explanation
 * @param waitlistPosition 1-based position when status is WAITLISTED or ALREADY_WAITLISTED, else 0
 */
public record EnrollResult(EnrollStatus status, String message, int waitlistPosition) {

    static EnrollResult of(EnrollStatus status, String message) {
        return new EnrollResult(status, message, 0);
    }
}
