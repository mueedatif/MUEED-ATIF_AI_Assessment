package com.example.waitlist.domain;

import java.util.List;

/** Consistent point-in-time copy of the offering state, taken under the service lock. */
public record OfferingSnapshot(String offeringId, int capacity, List<String> enrolled, List<String> waitlist) {

    public OfferingSnapshot {
        enrolled = List.copyOf(enrolled);
        waitlist = List.copyOf(waitlist);
    }
}
