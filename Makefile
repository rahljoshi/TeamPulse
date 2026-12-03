.DEFAULT_GOAL := verify

.PHONY: up down verify build test lint ensure-mvnw

ifeq ($(OS),Windows_NT)
  MVN := powershell -NoProfile -ExecutionPolicy Bypass -File scripts/mvn.ps1
else
  MVN := ./mvnw
endif

ifneq ($(OS),Windows_NT)
build test lint verify: ensure-mvnw

ensure-mvnw:
	chmod +x mvnw .githooks/pre-push
endif

up:
	docker compose up -d --wait

down:
	docker compose down

build:
	$(MVN) -f services/pom.xml -B -ntp -DskipTests package

test:
	$(MVN) -f services/pom.xml -B -ntp test
	python -m pytest

lint:
	$(MVN) -f services/pom.xml -B -ntp spotless:check
	node scripts/validate-contracts.mjs

verify:
	$(MVN) -f services/pom.xml -B -ntp verify
	node scripts/validate-contracts.mjs
	python -m pytest
