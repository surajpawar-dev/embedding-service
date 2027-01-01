package com.suraj.groundly.embedding.platform.error;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatusCode;

class CommonErrorCodeTest {

    @Test
    void mapsKnownStatusesAndFallsBackForOthers() {
        assertThat(CommonErrorCode.forStatus(HttpStatusCode.valueOf(404)))
                .isEqualTo(CommonErrorCode.NOT_FOUND);
        assertThat(CommonErrorCode.forStatus(HttpStatusCode.valueOf(418)))
                .isEqualTo(CommonErrorCode.VALIDATION_FAILED);
        assertThat(CommonErrorCode.forStatus(HttpStatusCode.valueOf(502)))
                .isEqualTo(CommonErrorCode.INTERNAL_ERROR);
    }
}
