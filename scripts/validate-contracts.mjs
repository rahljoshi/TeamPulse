import { readdirSync, readFileSync } from "node:fs";
import { join } from "node:path";
import { fileURLToPath } from "node:url";

const dir = fileURLToPath(new URL("../contracts/events/", import.meta.url));
const requiredByFile = {
  "activity-completed.schema.json": [
    "eventId",
    "userId",
    "teamId",
    "habitId",
    "activityType",
    "value",
    "occurredAt",
  ],
  "streak-updated.schema.json": ["userId", "activityType", "currentStreak"],
  "badge-awarded.schema.json": ["userId", "badgeCode", "awardedAt"],
  "challenge-progress-updated.schema.json": [
    "challengeId",
    "userId",
    "teamId",
    "deltaScore",
    "sourceEventId",
    "activityDate",
    "activityType",
  ],
  "reminder-due.schema.json": ["userId"],
};

const files = readdirSync(dir).filter((name) => name.endsWith(".schema.json")).sort();
const expected = Object.keys(requiredByFile).sort();
const errors = [];

if (files.join() !== expected.join()) {
  errors.push(`expected schemas ${expected.join(", ")}; found ${files.join(", ")}`);
}

for (const name of expected) {
  if (!files.includes(name)) {
    continue;
  }
  let schema;
  try {
    schema = JSON.parse(readFileSync(join(dir, name), "utf8"));
  } catch (error) {
    errors.push(`${name}: ${error.message}`);
    continue;
  }
  if (schema.$schema !== "https://json-schema.org/draft/2020-12/schema") {
    errors.push(`${name}: $schema must be draft 2020-12`);
  }
  if (schema.type !== "object" || schema.additionalProperties !== false) {
    errors.push(`${name}: must be a strict object`);
  }
  const required = schema.required ?? [];
  const expectedRequired = requiredByFile[name];
  if (required.join() !== expectedRequired.join()) {
    errors.push(`${name}: required fields must be ${expectedRequired.join(", ")}`);
  }
  for (const field of expectedRequired) {
    if (!schema.properties?.[field]) {
      errors.push(`${name}: missing property ${field}`);
    }
  }
}

if (errors.length > 0) {
  for (const error of errors) {
    console.error(error);
  }
  process.exit(1);
}

console.log(`validated ${expected.length} event schemas`);
