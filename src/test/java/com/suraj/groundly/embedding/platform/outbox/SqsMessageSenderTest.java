package com.suraj.groundly.embedding.platform.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.SendMessageRequest;

class SqsMessageSenderTest {

    private static SendMessageRequest sent(String queueUrl) {
        SqsClient client = mock(SqsClient.class);
        new SqsMessageSender(client).send(queueUrl, "{}", "group", "dedupe");
        ArgumentCaptor<SendMessageRequest> request =
                ArgumentCaptor.forClass(SendMessageRequest.class);
        verify(client).sendMessage(request.capture());
        return request.getValue();
    }

    @Test
    void fifoQueuesGetAGroupAndDeduplicationId() {
        SendMessageRequest request = sent("http://sqs/q.fifo");

        assertThat(request.messageGroupId()).isEqualTo("group");
        assertThat(request.messageDeduplicationId()).isEqualTo("dedupe");
    }

    @Test
    void standardQueuesGetNeither() {
        SendMessageRequest request = sent("http://sqs/q");

        assertThat(request.messageGroupId()).isNull();
        assertThat(request.messageBody()).isEqualTo("{}");
    }
}
