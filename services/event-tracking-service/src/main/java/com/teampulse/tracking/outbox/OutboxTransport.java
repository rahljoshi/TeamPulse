package com.teampulse.tracking.outbox;

import java.util.List;

public interface OutboxTransport {

  List<Boolean> send(List<OutboxEntity> rows);
}
