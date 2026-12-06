package com.example.waitlist.domain;

/** Outcome of an enrollment request. Expected failures are results, not exceptions. */
public enum EnrollStatus {
    ENROLLED,
    WAITLISTED,
    ALREADY_ENROLLED,
    ALREADY_WAITLISTED,
    PREREQUISITE_NOT_MET,
    UNKNOWN_LEARNER
}
