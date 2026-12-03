package com.teampulse.insight.insight;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.AttributeValue;
import software.amazon.awssdk.services.dynamodb.model.GetItemRequest;
import software.amazon.awssdk.services.dynamodb.model.QueryRequest;
import software.amazon.awssdk.services.dynamodb.model.QueryResponse;

final class DynamoReads {

  private final DynamoDbClient dynamo;

  DynamoReads(DynamoDbClient dynamo) {
    this.dynamo = dynamo;
  }

  List<Map<String, AttributeValue>> query(QueryRequest request) {
    List<Map<String, AttributeValue>> rows = new ArrayList<>();
    Map<String, AttributeValue> start = null;
    do {
      QueryRequest page =
          start == null ? request : request.toBuilder().exclusiveStartKey(start).build();
      QueryResponse response = dynamo.query(page);
      rows.addAll(response.items());
      start = response.hasLastEvaluatedKey() ? response.lastEvaluatedKey() : null;
    } while (start != null && !start.isEmpty());
    return rows;
  }

  Map<String, AttributeValue> get(GetItemRequest request) {
    return dynamo.getItem(request).item();
  }
}
