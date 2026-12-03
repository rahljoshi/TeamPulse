#!/bin/sh
# Phase 3 creates the bus only. Phase 4 adds rules, queues, and Lambdas to this script.
set -eu
BUS_NAME="${EVENTBRIDGE_BUS_NAME:-teampulse-bus}"
REGION="${AWS_DEFAULT_REGION:-us-east-1}"
if ! awslocal events describe-event-bus --name "$BUS_NAME" --region "$REGION" >/dev/null 2>&1; then
  awslocal events create-event-bus --name "$BUS_NAME" --region "$REGION"
fi
