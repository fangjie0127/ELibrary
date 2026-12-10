package com.example.elibrary.common.web;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;

import jakarta.validation.Validation;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.beanvalidation.SpringValidatorAdapter;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.example.elibrary.common.error.ErrorCode;
import com.example.elibrary.common.error.LibraryException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Verifies the error contract end to end through MockMvc: status mapping, validation detail, and the
 * guarantee that nothing internal leaks into a 500 response.
 */
class GlobalExceptionHandlerTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-01-01T09:00:00Z"), ZoneOffset.UTC);

    /** Second line of defence next to the exhaustive switch: all nine codes must be listed here too. */
    private static final Map<ErrorCode, HttpStatus> EXPECTED_STATUS = Map.ofEntries(
            Map.entry(ErrorCode.BOOK_NOT_FOUND, HttpStatus.NOT_FOUND),
            Map.entry(ErrorCode.LOAN_NOT_FOUND, HttpStatus.NOT_FOUND),
            Map.entry(ErrorCode.BOOK_NOT_AVAILABLE, HttpStatus.CONFLICT),
            Map.entry(ErrorCode.LOAN_LIMIT_REACHED, HttpStatus.CONFLICT),
            Map.entry(ErrorCode.DUPLICATE_ACTIVE_LOAN, HttpStatus.CONFLICT),
            Map.entry(ErrorCode.LOAN_ALREADY_RETURNED, HttpStatus.CONFLICT),
            Map.entry(ErrorCode.LOAN_NOT_OWNED, HttpStatus.FORBIDDEN),
            Map.entry(ErrorCode.INVALID_MEMBER_ID, HttpStatus.BAD_REQUEST),
            Map.entry(ErrorCode.VALIDATION_FAILED, HttpStatus.BAD_REQUEST));

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new FailureFixtureController())
                .setControllerAdvice(new GlobalExceptionHandler(CLOCK))
                .setValidator(new SpringValidatorAdapter(Validation.buildDefaultValidatorFactory().getValidator()))
                .build();
    }

    @Test
    void shouldMapEveryErrorCodeToExpectedStatus() throws Exception {
        assertThat(EXPECTED_STATUS).hasSameSizeAs(ErrorCode.values());

        for (Map.Entry<ErrorCode, HttpStatus> expectation : EXPECTED_STATUS.entrySet()) {
            ErrorCode code = expectation.getKey();
            mockMvc.perform(get("/fail/{code}", code.name()))
                    .andExpect(status().is(expectation.getValue().value()))
                    .andExpect(jsonPath("$.code").value(code.name()))
                    .andExpect(jsonPath("$.detail").value(code.defaultMessage()))
                    .andExpect(jsonPath("$.timestamp").exists())
                    .andExpect(jsonPath("$.instance").value("/fail/" + code.name()));
        }
    }

    @Test
    void shouldListFieldErrorsWhenRequestBodyFailsValidation() throws Exception {
        mockMvc.perform(post("/validate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[0].field").value("title"))
                .andExpect(jsonPath("$.errors[0].message").exists())
                .andExpect(jsonPath("$.timestamp").exists());
    }

    @Test
    void shouldNotLeakInternalDetailWhenUnexpectedExceptionIsThrown() throws Exception {
        MvcResult result = mockMvc.perform(get("/fail-unexpected"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(content().string(not(containsString("secret-internal-detail"))))
                .andExpect(content().string(not(containsString("IllegalStateException"))))
                .andExpect(content().string(not(containsString("java."))))
                .andReturn();

        assertThat(result.getResponse().getContentAsString()).doesNotContain("secret-internal-detail");
    }

    @RestController
    private static class FailureFixtureController {

        @GetMapping("/fail/{code}")
        String fail(@PathVariable String code) {
            throw new LibraryException(ErrorCode.valueOf(code));
        }

        @GetMapping("/fail-unexpected")
        String failUnexpected() {
            throw new IllegalStateException("secret-internal-detail");
        }

        @PostMapping("/validate")
        String validate(@Valid @RequestBody ValidateRequest request) {
            return request.title();
        }
    }

    private record ValidateRequest(@NotBlank String title) {
    }
}
