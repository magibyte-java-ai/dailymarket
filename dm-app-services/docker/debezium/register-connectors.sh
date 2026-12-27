#!/bin/sh
# Registers one Debezium PostgreSQL connector per service database. Each streams that database's
# outbox_events table (transactional outbox) through the Outbox Event Router:
#   topic   = dm.<service>.<event_type>.v1     (e.g. dm.order.order.placed.v1)
#   key     = aggregate_id                     (ordering per aggregate)
#   headers = id (event id, for inbox de-duplication), eventType, aggregateType
#   value   = the JSON payload
# PUT /connectors/<name>/config is idempotent, so re-running this script is safe.
set -eu
CONNECT_URL="${CONNECT_URL:-http://kafka-connect:8083}"

until curl -fs "$CONNECT_URL/connectors" >/dev/null; do echo "waiting for Kafka Connect..."; sleep 3; done

for svc in identity customer catalog content pricing inventory order payment loyalty delivery review care notification audit; do
  cat > /tmp/$svc.json <<JSON
{
  "connector.class": "io.debezium.connector.postgresql.PostgresConnector",
  "plugin.name": "pgoutput",
  "database.hostname": "${PG_HOST:-postgres}",
  "database.port": "5432",
  "database.user": "${PG_USER}",
  "database.password": "${PG_PASSWORD}",
  "database.dbname": "dm_$svc",
  "topic.prefix": "cdc.$svc",
  "table.include.list": "public.outbox_events",
  "slot.name": "dm_${svc}_outbox",
  "publication.name": "dm_${svc}_outbox",
  "publication.autocreate.mode": "filtered",
  "snapshot.mode": "no_data",
  "tombstones.on.delete": "false",
  "heartbeat.interval.ms": "10000",
  "transforms": "outbox",
  "transforms.outbox.type": "io.debezium.transforms.outbox.EventRouter",
  "transforms.outbox.table.field.event.id": "id",
  "transforms.outbox.table.field.event.key": "aggregate_id",
  "transforms.outbox.table.field.event.payload": "payload",
  "transforms.outbox.table.fields.additional.placement": "event_type:header:eventType,aggregate_type:header:aggregateType",
  "transforms.outbox.table.expand.json.payload": "true",
  "transforms.outbox.route.by.field": "event_type",
  "transforms.outbox.route.topic.replacement": "dm.$svc.\${routedByValue}.v1",
  "key.converter": "org.apache.kafka.connect.storage.StringConverter",
  "value.converter": "org.apache.kafka.connect.json.JsonConverter",
  "value.converter.schemas.enable": "false",
  "header.converter": "org.apache.kafka.connect.storage.SimpleHeaderConverter"
}
JSON
  curl -fsS -X PUT -H "Content-Type: application/json" --data @/tmp/$svc.json "$CONNECT_URL/connectors/dm-$svc-outbox/config" >/dev/null
  echo "registered dm-$svc-outbox"
done
