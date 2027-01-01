package com.suraj.groundly.embedding.adapter.inbound.sqs;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class RetryBackoffTest {

    @Test
    void doublesTheDelayOnEveryReceive() {
        assertThat(RetryBackoff.delaySeconds(1, 10, 120)).isEqualTo(10);
        assertThat(RetryBackoff.delaySeconds(2, 10, 120)).isEqualTo(20);
        assertThat(RetryBackoff.delaySeconds(3, 10, 120)).isEqualTo(40);
        assertThat(RetryBackoff.delaySeconds(4, 10, 120)).isEqualTo(80);
    }

    @Test
    void neverGoesAboveTheMaximum() {
        assertThat(RetryBackoff.delaySeconds(5, 10, 120)).isEqualTo(120);
        assertThat(RetryBackoff.delaySeconds(60, 10, 120)).isEqualTo(120);
        assertThat(RetryBackoff.delaySeconds(60, 10, 1_000_000)).isEqualTo(43_200);
    }

    @Test
    void zeroBaseMeansRetryAtOnce() {
        assertThat(RetryBackoff.delaySeconds(3, 0, 120)).isZero();
    }
}
