package com.teampulse.tracking.outbox;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import software.amazon.awssdk.services.eventbridge.model.PutEventsResponse;
import software.amazon.awssdk.services.eventbridge.model.PutEventsResultEntry;

class EventBridgeTransportTest {

  @Test
  void failedEntriesStayUnpublished() {
    PutEventsResponse response =
        PutEventsResponse.builder()
            .failedEntryCount(1)
            .entries(
                PutEventsResultEntry.builder().eventId("accepted").build(),
                PutEventsResultEntry.builder()
                    .errorCode("InternalFailure")
                    .errorMessage("unavailable")
                    .build())
            .build();

    assertThat(EventBridgeTransport.successes(response, 2)).containsExactly(true, false);
    assertThat(EventBridgeTransport.successes(response, 3)).containsExactly(false, false, false);
  }

  @Test
  void emptyResponsePublishesNothing() {
    PutEventsResponse response =
        PutEventsResponse.builder().failedEntryCount(1).entries(List.of()).build();
    assertThat(EventBridgeTransport.successes(response, 1)).containsExactly(false);
  }
}
