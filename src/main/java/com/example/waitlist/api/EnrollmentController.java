package com.example.waitlist.api;

import com.example.waitlist.domain.DropResult;
import com.example.waitlist.domain.EnrollResult;
import com.example.waitlist.domain.EnrollmentService;
import com.example.waitlist.domain.OfferingSnapshot;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** Thin HTTP layer: validates input and maps result statuses to HTTP codes. No business logic. */
@RestController
public class EnrollmentController {

    public record EnrollRequest(String learnerId) {}

    public record LearnerRequest(Set<String> completedCourses) {}

    public record ErrorBody(String error, String message) {}

    private final EnrollmentService service;

    public EnrollmentController(EnrollmentService service) {
        this.service = service;
    }

    @PutMapping("/learners/{learnerId}")
    public ResponseEntity<Void> registerLearner(@PathVariable String learnerId,
                                                @RequestBody LearnerRequest body) {
        service.registerLearner(learnerId, body.completedCourses());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/offerings/{offeringId}/enrollments")
    public ResponseEntity<?> enroll(@PathVariable String offeringId, @RequestBody EnrollRequest body) {
        if (!offeringMatches(offeringId)) {
            return unknownOffering(offeringId);
        }
        if (body == null || body.learnerId() == null || body.learnerId().isBlank()) {
            return ResponseEntity.badRequest().body(new ErrorBody("INVALID_REQUEST", "learnerId is required"));
        }
        EnrollResult result = service.enroll(body.learnerId());
        HttpStatus status = switch (result.status()) {
            case ENROLLED -> HttpStatus.CREATED;
            case WAITLISTED -> HttpStatus.ACCEPTED;
            case ALREADY_ENROLLED, ALREADY_WAITLISTED -> HttpStatus.CONFLICT;
            case PREREQUISITE_NOT_MET -> HttpStatus.UNPROCESSABLE_ENTITY;
            case UNKNOWN_LEARNER -> HttpStatus.NOT_FOUND;
        };
        return ResponseEntity.status(status).body(result);
    }

    @DeleteMapping("/offerings/{offeringId}/enrollments/{learnerId}")
    public ResponseEntity<?> drop(@PathVariable String offeringId, @PathVariable String learnerId) {
        if (!offeringMatches(offeringId)) {
            return unknownOffering(offeringId);
        }
        DropResult result = service.drop(learnerId);
        HttpStatus status = switch (result.status()) {
            case DROPPED -> HttpStatus.OK;
            case NOT_ENROLLED -> HttpStatus.CONFLICT;
            case UNKNOWN_LEARNER -> HttpStatus.NOT_FOUND;
        };
        return ResponseEntity.status(status).body(result);
    }

    @GetMapping("/offerings/{offeringId}")
    public ResponseEntity<?> state(@PathVariable String offeringId) {
        if (!offeringMatches(offeringId)) {
            return unknownOffering(offeringId);
        }
        OfferingSnapshot snapshot = service.snapshot();
        return ResponseEntity.ok(snapshot);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ErrorBody> badRequest(IllegalArgumentException e) {
        return ResponseEntity.badRequest().body(new ErrorBody("INVALID_REQUEST", e.getMessage()));
    }

    private boolean offeringMatches(String offeringId) {
        return service.offering().id().equals(offeringId);
    }

    private ResponseEntity<ErrorBody> unknownOffering(String offeringId) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(new ErrorBody("UNKNOWN_OFFERING", "No such offering: " + offeringId));
    }
}
