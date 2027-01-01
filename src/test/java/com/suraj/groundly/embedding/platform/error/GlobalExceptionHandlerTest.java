package com.suraj.groundly.embedding.platform.error;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

class GlobalExceptionHandlerTest {

    private final MockMvc mvc =
            MockMvcBuilders.standaloneSetup(new FailingController())
                    .setControllerAdvice(new GlobalExceptionHandler())
                    .build();

    @Test
    void anApplicationErrorKeepsItsStatusCodeAndDetail() throws Exception {
        mvc.perform(get("/fail/conflict"))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("CONFLICT"))
                .andExpect(jsonPath("$.detail").value("already there"))
                .andExpect(jsonPath("$.type").value("urn:groundly:problem:conflict"))
                .andExpect(jsonPath("$.instance").value("/fail/conflict"))
                .andExpect(jsonPath("$.timestamp").exists());
    }

    @Test
    void aServerSideApplicationErrorIsA5xx() throws Exception {
        mvc.perform(get("/fail/dependency"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("DEPENDENCY_UNAVAILABLE"));
    }

    @Test
    void anInvalidBodyListsEveryFieldError() throws Exception {
        mvc.perform(post("/fail/body").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[0].field").value("name"))
                .andExpect(jsonPath("$.detail").value("name must not be blank"));
    }

    @Test
    void aMissingParameterAndAWrongTypeAreBadRequests() throws Exception {
        mvc.perform(get("/fail/param"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        mvc.perform(get("/fail/param").param("count", "abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void aWrongMethodKeepsItsStatus() throws Exception {
        mvc.perform(post("/fail/conflict"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.code").value("METHOD_NOT_ALLOWED"));
    }

    @Test
    void securityAndConstraintErrorsMapToTheirStatus() throws Exception {
        mvc.perform(get("/fail/denied"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        mvc.perform(get("/fail/unauthenticated"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
        mvc.perform(get("/fail/constraint"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void anUnexpectedErrorHidesItsMessage() throws Exception {
        mvc.perform(get("/fail/boom"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
                .andExpect(jsonPath("$.detail").value(CommonErrorCode.INTERNAL_ERROR.title()));
    }

    record Body(@NotBlank String name) {}

    @RestController
    static class FailingController {

        @GetMapping("/fail/conflict")
        String conflict() {
            throw new ApplicationException(CommonErrorCode.CONFLICT, "already there");
        }

        @GetMapping("/fail/dependency")
        String dependency() {
            throw new ApplicationException(
                    CommonErrorCode.DEPENDENCY_UNAVAILABLE,
                    "store down",
                    new IllegalStateException("down"));
        }

        @PostMapping("/fail/body")
        String body(@Valid @RequestBody Body body) {
            return body.name();
        }

        @GetMapping("/fail/param")
        String param(@RequestParam int count) {
            return String.valueOf(count);
        }

        @GetMapping("/fail/denied")
        String denied() {
            throw new AccessDeniedException("no");
        }

        @GetMapping("/fail/unauthenticated")
        String unauthenticated() {
            throw new BadCredentialsException("no");
        }

        @GetMapping("/fail/constraint")
        String constraint() {
            throw new ConstraintViolationException("bad", Set.of());
        }

        @GetMapping("/fail/boom")
        String boom() {
            throw new IllegalStateException("secret internal detail");
        }
    }
}
