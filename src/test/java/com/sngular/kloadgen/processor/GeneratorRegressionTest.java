/*
 *  This Source Code Form is subject to the terms of the Mozilla Public
 *  * License, v. 2.0. If a copy of the MPL was not distributed with this
 *  * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.sngular.kloadgen.processor;

import java.util.Arrays;
import java.util.List;

import com.google.protobuf.ByteString;
import com.google.protobuf.Descriptors;
import com.google.protobuf.DynamicMessage;
import com.sngular.kloadgen.common.SchemaTypeEnum;
import com.sngular.kloadgen.model.FieldValueMapping;
import com.sngular.kloadgen.parsedschema.ParsedSchema;
import com.sngular.kloadgen.processor.util.SchemaProcessorUtils;
import com.sngular.kloadgen.randomtool.generator.StatelessGeneratorTool;
import com.sngular.kloadgen.schemaregistry.adapter.impl.BaseSchemaMetadata;
import com.sngular.kloadgen.schemaregistry.adapter.impl.ConfluentSchemaMetadata;
import com.sngular.kloadgen.serializer.EnrichedRecord;
import org.apache.avro.Schema;
import org.apache.avro.generic.GenericRecord;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.Test;

class GeneratorRegressionTest {

  private static final BaseSchemaMetadata<?> METADATA =
      new BaseSchemaMetadata<>(ConfluentSchemaMetadata.parse(new io.confluent.kafka.schemaregistry.client.SchemaMetadata(1, 1, "")));

  @Test
  void allOptionalAvroFieldsStillProduceRecordAndDoNotMutateMappings() {
    final String schemaString = "{\"type\":\"record\",\"name\":\"Opt\",\"namespace\":\"test\",\"fields\":["
        + "{\"name\":\"randomNumber\",\"type\":[\"null\",\"string\"]},{\"name\":\"randomCode\",\"type\":[\"null\",\"string\"]}]}";
    final Schema schema = new Schema.Parser().parse(schemaString);
    final List<FieldValueMapping> mappings = Arrays.asList(
        FieldValueMapping.builder().fieldName("randomNumber").fieldType("string").valueLength(0).fieldValueList("[null]").required(false)
                         .isAncestorRequired(false).build(),
        FieldValueMapping.builder().fieldName("randomCode").fieldType("string").valueLength(0).fieldValueList("[null]").required(false)
                         .isAncestorRequired(false).build());

    final SchemaProcessor processor = new SchemaProcessor();
    processor.processSchema(SchemaTypeEnum.AVRO, schema, METADATA, mappings);
    final EnrichedRecord first = (EnrichedRecord) processor.next();
    Assertions.assertThat(first).isNotNull();
    Assertions.assertThat(first.getGenericRecord()).isNotNull();
    final EnrichedRecord second = (EnrichedRecord) processor.next();
    Assertions.assertThat(second).isNotNull();
    Assertions.assertThat(mappings.get(0).getRequired()).isFalse();
  }

  @Test
  void fixedArrayValuesAreGeneratedWithoutDuplicatesInOrder() {
    final List<String> values = List.of("SUNDAY", "MONDAY", "TUESDAY", "WEDNESDAY", "THURSDAY", "FRIDAY", "SATURDAY", "HOL");
    final Object generated = new StatelessGeneratorTool().generateArray("days[]", "it", 8, 0, values);
    Assertions.assertThat((List<Object>) generated).containsExactlyElementsOf(values);

    final Object fixed = new StatelessGeneratorTool().generateArray("days[]", "string-array", 8, 0, values);
    Assertions.assertThat((List<Object>) fixed).containsExactlyElementsOf(values);

    final Object wrapped = new StatelessGeneratorTool().generateArray("days[]", "string-array", 10, 0, values);
    Assertions.assertThat((List<Object>) wrapped).containsExactly("SUNDAY", "MONDAY", "TUESDAY", "WEDNESDAY", "THURSDAY", "FRIDAY", "SATURDAY",
                                                             "HOL", "SUNDAY", "MONDAY");
  }

  @Test
  void sequenceOrderForProtobufIteratorsAndBytesSupport() {
    final io.confluent.kafka.schemaregistry.protobuf.ProtobufSchema protobufSchema =
        new io.confluent.kafka.schemaregistry.protobuf.ProtobufSchema(
            "syntax = \"proto3\"; package demo; message Payload { string code = 1; bytes body = 2; repeated string tags = 3; }");
    final List<FieldValueMapping> mappings = List.of(
        FieldValueMapping.builder().fieldName("code").fieldType("it").valueLength(0).fieldValueList("[\"A\",\"B\",\"C\"]").required(true)
                         .isAncestorRequired(true).build(),
        FieldValueMapping.builder().fieldName("body").fieldType("ByteString").valueLength(4).fieldValueList("").required(true)
                         .isAncestorRequired(true).build(),
        FieldValueMapping.builder().fieldName("tags[3]").fieldType("it").valueLength(0).fieldValueList("[\"X\",\"Y\",\"Z\"]").required(true)
                         .isAncestorRequired(true).build());
    final ParsedSchema parsedSchema = new ParsedSchema(protobufSchema.rawSchema(), SchemaTypeEnum.PROTOBUF.name());
    final SchemaProcessor processor = new SchemaProcessor();
    processor.processSchema(SchemaTypeEnum.PROTOBUF, parsedSchema.rawSchema(), METADATA, mappings);

    final DynamicMessage first = (DynamicMessage) ((EnrichedRecord) processor.next()).getGenericRecord();
    final DynamicMessage second = (DynamicMessage) ((EnrichedRecord) processor.next()).getGenericRecord();
    Assertions.assertThat(first.getField(first.getDescriptorForType().findFieldByName("code"))).isEqualTo("A");
    Assertions.assertThat(second.getField(second.getDescriptorForType().findFieldByName("code"))).isEqualTo("B");
    Assertions.assertThat(first.getField(first.getDescriptorForType().findFieldByName("body"))).isInstanceOf(ByteString.class);
    Assertions.assertThat(((ByteString) first.getField(first.getDescriptorForType().findFieldByName("body"))).size()).isEqualTo(4);
    Assertions.assertThat((List<Object>) first.getField(first.getDescriptorForType().findFieldByName("tags"))).containsExactly("X", "Y", "Z");
    Assertions.assertThat((List<Object>) second.getField(second.getDescriptorForType().findFieldByName("tags"))).containsExactly("X", "Y", "Z");

    Assertions.assertThat(protobufSchema.toDescriptor()).isNotNull();
  }

  @Test
  void nestedAvroArrayIteratorDoesNotDuplicateOrRandomizeValues() {
    final String schemaString = "{\"type\":\"record\",\"name\":\"Foo\",\"namespace\":\"xyz\",\"fields\":["
        + "{\"name\":\"days\",\"type\":{\"type\":\"array\",\"items\":{\"type\":\"record\",\"name\":\"Day\","
        + "\"fields\":[{\"name\":\"day\",\"type\":\"string\"}]}}}]}";
    final Schema schema = new Schema.Parser().parse(schemaString);
    final List<String> values = List.of("SUNDAY", "MONDAY", "TUESDAY", "WEDNESDAY", "THURSDAY", "FRIDAY", "SATURDAY", "HOL");
    final List<FieldValueMapping> mappings = List.of(
        FieldValueMapping.builder().fieldName("days[8].day").fieldType("it").valueLength(0).fieldValueList(values.toString()).required(true)
                         .isAncestorRequired(true).build());
    final SchemaProcessor processor = new SchemaProcessor();
    processor.processSchema(SchemaTypeEnum.AVRO, schema, METADATA, mappings);

    for (int i = 0; i < 2; i++) {
      final GenericRecord record = (GenericRecord) ((EnrichedRecord) processor.next()).getGenericRecord();
      final List<?> days = (List<?>) record.get("days");
      Assertions.assertThat(days).hasSize(8);
      final List<String> dayValues = days.stream().map(day -> ((GenericRecord) day).get("day").toString()).toList();
      Assertions.assertThat(dayValues).containsExactlyElementsOf(values);
    }
  }

  @Test
  void sendsAvroSchemaWithEnumsUnionsLogicalTypesAndOptionalFields() {
    final String schemaString = "{\"type\":\"record\",\"name\":\"abc\",\"namespace\":\"xyz\",\"fields\":["
        + "{\"name\":\"sourceId\",\"type\":\"string\"},"
        + "{\"name\":\"sourceSystem\",\"type\":{\"type\":\"enum\",\"name\":\"SourceSystem\",\"symbols\":[\"Example\"]}},"
        + "{\"name\":\"sourceType\",\"type\":{\"type\":\"enum\",\"name\":\"SourceType\",\"symbols\":[\"a\",\"c\",\"s\",\"Test\"]}},"
        + "{\"name\":\"date\",\"type\":{\"type\":\"long\",\"logicalType\":\"timestamp-millis\"}},"
        + "{\"name\":\"customerId\",\"type\":{\"type\":\"string\",\"logicalType\":\"uuid\"}},"
        + "{\"name\":\"sourceRecord\",\"type\":[\"null\",\"string\"]},"
        + "{\"name\":\"createdOn\",\"type\":[\"null\",{\"type\":\"long\",\"logicalType\":\"timestamp-millis\"}]},"
        + "{\"name\":\"visibility\",\"type\":[\"null\",{\"type\":\"enum\",\"name\":\"Visibility\",\"symbols\":[\"Private\",\"Public\"]}]},"
        + "{\"name\":\"isActive\",\"type\":[\"null\",\"boolean\"]}]}";
    final Schema schema = new Schema.Parser().parse(schemaString);
    final List<FieldValueMapping> mappings = new com.sngular.kloadgen.extractor.extractors.avro.AvroConfluentExtractor().processSchema(schema);
    final SchemaProcessor processor = new SchemaProcessor();
    processor.processSchema(SchemaTypeEnum.AVRO, schema, METADATA, mappings);
    final EnrichedRecord record = (EnrichedRecord) processor.next();
    Assertions.assertThat(record.getGenericRecord()).isNotNull();
    final byte[] serialized = new com.sngular.kloadgen.serializer.AvroSerializer<>().serialize("topic", record);
    Assertions.assertThat(serialized).isNotNull().isNotEmpty();
    final var deserializer = new com.sngular.kloadgen.serializer.AvroDeserializer();
    deserializer.configure(java.util.Map.of("value.subject.schema", schema.toString()), false);
    Assertions.assertThat(deserializer.deserialize("topic", serialized)).isNotNull();
  }
}
