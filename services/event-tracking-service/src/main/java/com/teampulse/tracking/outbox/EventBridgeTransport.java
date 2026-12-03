package com.teampulse.tracking.outbox;

import com.teampulse.tracking.config.EventBridgeProperties;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.services.eventbridge.EventBridgeClient;
import software.amazon.awssdk.services.eventbridge.model.PutEventsRequest;
import software.amazon.awssdk.services.eventbridge.model.PutEventsRequestEntry;
import software.amazon.awssdk.services.eventbridge.model.PutEventsResponse;
import software.amazon.awssdk.services.eventbridge.model.PutEventsResultEntry;

@Component
public class EventBridgeTransport implements OutboxTransport {

  private final EventBridgeClient client;
  private final EventBridgeProperties properties;

  public EventBridgeTransport(EventBridgeClient client, EventBridgeProperties properties) {
    this.client = client;
    this.properties = properties;
  }

  @Override
  public List<Boolean> send(List<OutboxEntity> rows) {
    List<PutEventsRequestEntry> entries = new ArrayList<>();
    for (OutboxEntity row : rows) {
      entries.add(
          PutEventsRequestEntry.builder()
              .eventBusName(properties.getBusName())
              .source(properties.getSource())
              .detailType(properties.getDetailType())
              .detail(row.getPayloadJson())
              .build());
    }
    PutEventsResponse response =
        client.putEvents(PutEventsRequest.builder().entries(entries).build());
    return successes(response, rows.size());
  }

  static List<Boolean> successes(PutEventsResponse response, int expected) {
    List<PutEventsResultEntry> entries = response.entries();
    if (entries == null || entries.size() != expected) {
      return java.util.Collections.nCopies(expected, false);
    }
    List<Boolean> results = new ArrayList<>();
    for (PutEventsResultEntry entry : entries) {
      boolean accepted =
          entry.errorCode() == null && entry.eventId() != null && !entry.eventId().isBlank();
      results.add(accepted);
    }
    return results;
  }
}
