package com.teampulse.challenge.progress;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.teampulse.challenge.config.ChallengeProperties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.Message;
import software.amazon.awssdk.services.sqs.model.ReceiveMessageRequest;
import software.amazon.awssdk.services.sqs.model.ReceiveMessageResponse;

@ExtendWith(MockitoExtension.class)
class ProgressPollerTest {

  @Mock private SqsClient sqs;
  @Mock private ProgressService progress;

  @Test
  void aMalformedMessageStaysOnTheQueueForTheDeadLetterPolicy() {
    ChallengeProperties properties = properties();
    when(sqs.receiveMessage(any(ReceiveMessageRequest.class)))
        .thenReturn(
            ReceiveMessageResponse.builder()
                .messages(Message.builder().messageId("m1").body("{").receiptHandle("r1").build())
                .build());
    doThrow(new IllegalArgumentException("malformed")).when(progress).apply("{");
    new ProgressPoller(sqs, properties, progress).poll();
    verify(sqs, never())
        .deleteMessage(any(software.amazon.awssdk.services.sqs.model.DeleteMessageRequest.class));
  }

  @Test
  void aHandledMessageIsDeletedOnce() {
    ChallengeProperties properties = properties();
    when(sqs.receiveMessage(any(ReceiveMessageRequest.class)))
        .thenReturn(
            ReceiveMessageResponse.builder()
                .messages(
                    Message.builder()
                        .messageId("m1")
                        .body("{\"detail\":{}}")
                        .receiptHandle("r1")
                        .build())
                .build());
    new ProgressPoller(sqs, properties, progress).poll();
    verify(sqs)
        .deleteMessage(any(software.amazon.awssdk.services.sqs.model.DeleteMessageRequest.class));
  }

  private static ChallengeProperties properties() {
    ChallengeProperties properties = new ChallengeProperties();
    properties.setQueueUrl("http://localhost:4566/000000000000/challenge-progress-q");
    return properties;
  }
}
