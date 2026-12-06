package com.example.waitlist.api;

import com.example.waitlist.domain.EnrollmentService;
import com.example.waitlist.domain.Offering;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Wires the one offering from application.properties (course.offering.*). */
@Configuration
public class OfferingConfig {

    @Bean
    Offering offering(@Value("${course.offering.id:CS201}") String id,
                      @Value("${course.offering.capacity:2}") int capacity,
                      @Value("${course.offering.prerequisites:CS101}") String prerequisites) {
        Set<String> prereqs = Arrays.stream(prerequisites.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .collect(Collectors.toSet());
        return new Offering(id, capacity, prereqs);
    }

    @Bean
    EnrollmentService enrollmentService(Offering offering) {
        return new EnrollmentService(offering);
    }
}
