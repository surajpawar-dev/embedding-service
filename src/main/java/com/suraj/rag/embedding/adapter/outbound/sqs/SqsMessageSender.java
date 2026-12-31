package com.suraj.rag.embedding.adapter.outbound.sqs;

import com.suraj.rag.embedding.platform.aop.Monitored;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.SendMessageRequest;

/** Sends one message to a queue. FIFO queues also get a group and a deduplication id. */
@Component
@Monitored
@ConditionalOnProperty(prefix = "event-publisher", name = "mode", havingValue = "sqs")
public class SqsMessageSender {

    private static final String FIFO_SUFFIX = ".fifo";

    private final SqsClient sqsClient;

    public SqsMessageSender(SqsClient sqsClient) {
        this.sqsClient = sqsClient;
    }

    public void send(String queueUrl, String body, String messageGroup, String deduplicationId) {
        SendMessageRequest.Builder request =
                SendMessageRequest.builder().queueUrl(queueUrl).messageBody(body);
        if (queueUrl.endsWith(FIFO_SUFFIX)) {
            request.messageGroupId(messageGroup).messageDeduplicationId(deduplicationId);
        }
        sqsClient.sendMessage(request.build());
    }
}
