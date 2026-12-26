# Issue resolution notes

This document records the triage and resolution of the open issue backlog for the Java 21+ / Java 25 compatible release.

## Bug fixes included in code

- **#332 — ProtobufSerializer NullPointerException**: null-safe schema metadata handling, binary protobuf schema id encoding, descriptor caching, robust protobuf descriptor validation, and regression tests for imports, references, bytes and nested types.
- **#395 — Schema Registry URL in Consumer**: regression coverage for `schema.registry.url`/`apicurio.registry.url` propagation for Confluent and Apicurio consumers.
- **#397 — Avro schemas with references**: Apicurio reference resolution loads referenced artifacts in dependency order before parsing the main Avro schema; Confluent resolution uses the configured providers. Covered by `ApicurioSchemaReferenceTest`.
- **#405 — Avro all optional fields**: `SchemaProcessor` now works on fresh copies of the field mappings and never leaves an empty processing queue; at least one optional field is processed deterministically.
- **#419 — PKIX / Schema Registry SSL**: SSL keystore/truststore properties are propagated through `SchemaRegistryConfigElement`, `SchemaRegistryConfigPropertyEditor`, `SamplerUtil` and the Apicurio/Confluent clients. Maven/JDK truststore guidance is documented in `docs/schema-registry.md`.
- **#423 — JSON value schema serializer exception**: schema type is inferred from manually supplied schema content, labels are corrected, schema type editor is editable, serializer selection is fixed, and JSON serialization errors are thrown instead of swallowed.
- **#424 — Simple Key Config serializer exception**: key types are normalized (`integer` → `int`, etc.), types are inferred from standard Kafka serializers, and simple keys are generated with the correct Java type. The key generator also uses the key serializer property instead of the value serializer property.
- **#428 — `String.toUpperCase()` on null registry**: key generator registry properties now include `SCHEMA_REGISTRY_NAME`; registry lookups validate blank/unknown names with a `KLoadGenException`.
- **#429 — Consumer does not show consumed messages**: the consumer polls with the remaining timeout, processes and returns all records from the poll, commits once only for processed records, never returns a null `SampleResult`, and no longer calls `Thread.stop()`.
- **#434 — Protobuf bytes fields**: protobuf `bytes`/`ByteString` fields are generated and coerced to `ByteString` correctly.
- **#435 — `sasl.jaas.config` not applied**: producer and consumer share the same Kafka client property builder, applying `security.protocol`, SASL/Kerberos, inline/file JAAS, SSL and custom `_` properties. Producer no longer silently leaves `producer` null on setup failure.
- **#440 — Protobuf parameter values not in sequence order**: `ProtoBufGeneratorTool` supports `it` and `seq` for scalar fields, enums and arrays with deterministic ordering; equivalent fixes cover Avro and JSON stateless arrays.
- **#446 — Unable to send message through Producer**: fixed no-key records (null key instead of duplicating the value as key), producer configuration propagation, serializer selection, wire format and thread-safety. Duplicate enum symbols in the reported schema are rejected by Avro; validate the schema and use unique enum symbols.
- **#448 — Arrays with fixed values randomized/duplicated**: fixed value lists for arrays are consumed deterministically without duplicates within an array; repeated messages cycle the list. Static generator context was replaced by per-factory state to avoid cross-thread corruption.

## Already resolved / verified

- **#433 — JMeter 5.6.3**: `pom.xml` and `pom-maven-central.xml` already use JMeter `5.6.3`. CI and docs now reference Java 21+ and JMeter 5.6.3.

## Support / feature decisions

- **#237 — JMeter Plugin Manager**: evaluated; distribution remains Maven Central + plugin JAR/wiki. Adding to the external JMeter Plugins Manager requires a separate release/metadata ownership decision and is not part of the bugfix scope.
- **#384 — AsyncAPI integration**: new extractor/feature rather than a bug. Recommended implementation path: add an AsyncAPI parser adapter producing the same flattened `FieldValueMapping` model (channels/messages → value schemas) and a `SchemaTypeEnum` extension; tracked as a roadmap item.
- **#387 — Blazemeter Kafka connection**: no reproducible code defect; added troubleshooting guidance (broker egress/allow-list, JMeter plugin placement, client logs, version matrix) in `docs/debugging.md`.
- **#432 — Google Pub/Sub integration**: requires a transport abstraction beyond the Kafka producer/consumer samplers; converted to a roadmap discussion and not planned in this release.
