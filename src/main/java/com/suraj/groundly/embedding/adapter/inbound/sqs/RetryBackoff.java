package com.suraj.groundly.embedding.adapter.inbound.sqs;

/**
 * Works out how long a failed SQS message stays hidden before it is tried again.
 *
 * <p>The delay doubles with every receive (base, 2 x base, 4 x base, ...) and never goes above the
 * configured maximum, so a short outage of Ollama or OpenSearch is retried within seconds instead
 * of waiting for the full visibility timeout.
 */
final class RetryBackoff {

    /** SQS rejects a visibility timeout above 12 hours. */
    private static final int SQS_MAX_VISIBILITY_SECONDS = 43_200;

    private RetryBackoff() {}

    static int delaySeconds(int receiveCount, int baseDelaySeconds, int maxDelaySeconds) {
        if (baseDelaySeconds <= 0 || receiveCount <= 0) {
            return 0;
        }
        int cap = Math.min(Math.max(maxDelaySeconds, 0), SQS_MAX_VISIBILITY_SECONDS);
        int exponent = Math.min(receiveCount - 1, 20);
        long delay = (long) baseDelaySeconds << exponent;
        return (int) Math.min(delay, cap);
    }
}
