package com.example.waitlist.api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;

/** Capacity 2, prerequisite CS101 (from application.properties). Fresh context per test. */
@SpringBootTest
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class EnrollmentControllerTest {

    @Autowired
    MockMvc mvc;

    @BeforeEach
    void learners() throws Exception {
        for (String id : new String[] {"a", "b", "c"}) {
            register(id, "[\"CS101\"]");
        }
        register("nope", "[]");
    }

    private void register(String id, String courses) throws Exception {
        mvc.perform(put("/learners/" + id).contentType(MediaType.APPLICATION_JSON)
                .content("{\"completedCourses\":" + courses + "}")).andExpect(status().isNoContent());
    }

    private org.springframework.test.web.servlet.ResultActions enroll(String id) throws Exception {
        return mvc.perform(post("/offerings/CS201/enrollments").contentType(MediaType.APPLICATION_JSON)
                .content("{\"learnerId\":\"" + id + "\"}"));
    }

    @Test
    void enrollThenWaitlistThenDropPromotes() throws Exception {
        enroll("a").andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("ENROLLED"));
        enroll("b").andExpect(status().isCreated());
        enroll("c").andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("WAITLISTED"))
                .andExpect(jsonPath("$.waitlistPosition").value(1));

        mvc.perform(delete("/offerings/CS201/enrollments/a"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.promoted[0]").value("c"));

        mvc.perform(get("/offerings/CS201"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enrolled.length()").value(2))
                .andExpect(jsonPath("$.waitlist.length()").value(0));
    }

    @Test
    void duplicateEnrollIs409() throws Exception {
        enroll("a").andExpect(status().isCreated());
        enroll("a").andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value("ALREADY_ENROLLED"));
    }

    @Test
    void prerequisiteFailureIs422() throws Exception {
        enroll("nope").andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.status").value("PREREQUISITE_NOT_MET"));
    }

    @Test
    void unknownLearnerIs404() throws Exception {
        enroll("ghost").andExpect(status().isNotFound());
        mvc.perform(delete("/offerings/CS201/enrollments/ghost")).andExpect(status().isNotFound());
    }

    @Test
    void repeatedDropIs409AndStateUnchanged() throws Exception {
        enroll("a").andExpect(status().isCreated());
        mvc.perform(delete("/offerings/CS201/enrollments/a")).andExpect(status().isOk());
        mvc.perform(delete("/offerings/CS201/enrollments/a"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value("NOT_ENROLLED"));
        mvc.perform(get("/offerings/CS201")).andExpect(jsonPath("$.enrolled.length()").value(0));
    }

    @Test
    void blankLearnerIdIs400() throws Exception {
        enroll(" ").andExpect(status().isBadRequest());
    }

    @Test
    void unknownOfferingIs404() throws Exception {
        mvc.perform(get("/offerings/NOPE")).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("UNKNOWN_OFFERING"));
    }
}
