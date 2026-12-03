package com.teampulse.tracking.outbox;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

public final class FakeOutboxTransport implements OutboxTransport {

  private final List<UUID> attempts = new CopyOnWriteArrayList<>();
  private final List<String> payloads = new CopyOnWriteArrayList<>();
  private volatile RuntimeException failure;
  private volatile List<Boolean> scripted;
  private volatile CountDownLatch entered;
  private volatile CountDownLatch release;
  private final AtomicBoolean blockedOnce = new AtomicBoolean(false);

  public void reset() {
    attempts.clear();
    payloads.clear();
    failure = null;
    scripted = null;
    entered = null;
    release = null;
    blockedOnce.set(false);
  }

  public void failNext(RuntimeException exception) {
    this.failure = exception;
  }

  public void script(List<Boolean> results) {
    this.scripted = results;
  }

  public void blockFirstSend(CountDownLatch entered, CountDownLatch release) {
    this.entered = entered;
    this.release = release;
    blockedOnce.set(false);
  }

  public List<UUID> attempts() {
    return attempts;
  }

  public List<String> payloads() {
    return payloads;
  }

  @Override
  public List<Boolean> send(List<OutboxEntity> rows) {
    if (entered != null && blockedOnce.compareAndSet(false, true)) {
      entered.countDown();
      try {
        if (!release.await(5, TimeUnit.SECONDS)) {
          throw new IllegalStateException("publisher lock was not released");
        }
      } catch (InterruptedException ex) {
        Thread.currentThread().interrupt();
        throw new IllegalStateException(ex);
      }
    }
    if (failure != null) {
      RuntimeException thrown = failure;
      failure = null;
      throw thrown;
    }
    rows.forEach(
        row -> {
          attempts.add(row.getId());
          payloads.add(row.getPayloadJson());
        });
    List<Boolean> scriptedResult = scripted;
    scripted = null;
    if (scriptedResult != null) {
      return scriptedResult;
    }
    return rows.stream().map(row -> Boolean.TRUE).toList();
  }
}
