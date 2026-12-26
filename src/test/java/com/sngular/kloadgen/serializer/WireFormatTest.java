/*
 *  This Source Code Form is subject to the terms of the Mozilla Public
 *  * License, v. 2.0. If a copy of the MPL was not distributed with this
 *  * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.sngular.kloadgen.serializer;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import com.google.protobuf.DescriptorProtos.DescriptorProto;
import com.google.protobuf.DescriptorProtos.FieldDescriptorProto;
import com.google.protobuf.DescriptorProtos.FileDescriptorProto;
import com.google.protobuf.Descriptors;
import com.google.protobuf.DynamicMessage;
import com.sngular.kloadgen.schemaregistry.adapter.impl.ConfluentSchemaMetadata;
import io.apicurio.registry.serde.SerdeConfig;
import io.apicurio.registry.serde.SerdeHeaders;
import org.apache.avro.Schema;
import org.apache.avro.generic.GenericData;
import org.apache.avro.generic.GenericRecord;
import org.apache.kafka.common.errors.SerializationException;
import org.apache.kafka.common.header.internals.RecordHeaders;
import org.junit.jupiter.api.Test;
import org.assertj.core.api.Assertions;

class WireFormatTest {

  private static final String AVRO_SCHEMA = "{\"type\":\"record\",\"name\":\"Test\",\"fields\":[{\"name\":\"name\",\"type\":\"string\"}]}";

  private EnrichedRecord avroRecord(final int id) {
    final Schema schema = new Schema.Parser().parse(AVRO_SCHEMA);
    final GenericRecord record = new GenericData.Record(schema);
    record.put("name", "hello");
    return EnrichedRecord.builder()
                         .schemaMetadata(ConfluentSchemaMetadata.parse(new io.confluent.kafka.schemaregistry.client.SchemaMetadata(id, 1, AVRO_SCHEMA)))
                         .genericRecord(record)
                         .build();
  }

  @Test
  void confluentAvroWireFormatUsesFourByteBigEndianId() {
    final EnrichedRecord record = avroRecord(42);
    final AvroSerializer<EnrichedRecord> serializer = new AvroSerializer<>();
    serializer.configure(Map.of(), false);
    final byte[] bytes = serializer.serialize("topic", record);

    Assertions.assertThat(bytes[0]).isEqualTo((byte) 0);
    final int id = ByteBuffer.wrap(bytes, 1, Integer.BYTES).getInt();
    Assertions.assertThat(id).isEqualTo(42);

    final AvroDeserializer deserializer = new AvroDeserializer();
    deserializer.configure(Map.of("value.subject.schema", AVRO_SCHEMA), false);
    final Object result = (GenericRecord) deserializer.deserialize("topic", bytes);
    Assertions.assertThat(result.toString()).contains("hello");
  }

  @Test
  void apicurioEightByteAndLegacyFourBytePayloadFormats() {
    final EnrichedRecord record = avroRecord(42);

    final AvroSerializer<EnrichedRecord> serializer = new AvroSerializer<>();
    serializer.configure(Map.of(SerdeConfig.REGISTRY_URL, "http://localhost:8080", SerdeConfig.ENABLE_HEADERS, "false"), false);
    final byte[] bytes = serializer.serialize("topic", record);
    Assertions.assertThat(bytes[0]).isEqualTo((byte) 0);
    Assertions.assertThat(ByteBuffer.wrap(bytes, 1, Long.BYTES).getLong()).isEqualTo(42L);

    serializer.configure(Map.of(SerdeConfig.REGISTRY_URL, "http://localhost:8080", SerdeConfig.ENABLE_HEADERS, "false",
                                SerdeConfig.ENABLE_CONFLUENT_ID_HANDLER, "true"), false);
    final byte[] legacyBytes = serializer.serialize("topic", record);
    Assertions.assertThat(ByteBuffer.wrap(legacyBytes, 1, Integer.BYTES).getInt()).isEqualTo(42);
  }

  @Test
  void apicurioHeadersModeWritesIdInHeaderAndRawPayload() {
    final EnrichedRecord record = avroRecord(42);
    final AvroSerializer<EnrichedRecord> serializer = new AvroSerializer<>();
    serializer.configure(Map.of(SerdeConfig.REGISTRY_URL, "http://localhost:8080", SerdeConfig.ENABLE_HEADERS, "true"), false);
    final RecordHeaders headers = new RecordHeaders();
    final byte[] bytes = serializer.serialize("topic", headers, record);
    Assertions.assertThat(bytes[0]).isNotEqualTo((byte) 0);
    Assertions.assertThat(headers.lastHeader(SerdeHeaders.HEADER_VALUE_GLOBAL_ID)).isNotNull();
    Assertions.assertThat(ByteBuffer.wrap(headers.lastHeader(SerdeHeaders.HEADER_VALUE_GLOBAL_ID).value()).getLong()).isEqualTo(42L);

    final AvroDeserializer deserializer = new AvroDeserializer();
    deserializer.configure(Map.of("value.subject.schema", AVRO_SCHEMA, SerdeConfig.REGISTRY_URL, "http://localhost:8080",
                                  SerdeConfig.ENABLE_HEADERS, "true"), false);
    Assertions.assertThat(deserializer.deserialize("topic", headers, bytes).toString()).contains("hello");
  }

  @Test
  void protobufWireFormatUsesBigEndianIdAndHandlesNullMetadata() throws Exception {
    final FileDescriptorProto fileProto = FileDescriptorProto.newBuilder()
                                                              .setName("test.proto")
                                                              .setSyntax("proto3")
                                                              .addMessageType(DescriptorProto.newBuilder().setName("M")
                                                                                 .addField(FieldDescriptorProto.newBuilder().setName("name")
                                                                                                               .setNumber(1)
                                                                                                               .setLabel(FieldDescriptorProto.Label.LABEL_OPTIONAL)
                                                                                                               .setType(FieldDescriptorProto.Type.TYPE_STRING)))
                                                              .build();
    final Descriptors.FileDescriptor fileDescriptor = Descriptors.FileDescriptor.buildFrom(fileProto, new Descriptors.FileDescriptor[0]);
    final Descriptors.Descriptor descriptor = fileDescriptor.findMessageTypeByName("M");
    final DynamicMessage message = DynamicMessage.newBuilder(descriptor).setField(descriptor.findFieldByName("name"), "proto").build();
    final EnrichedRecord record = EnrichedRecord.builder()
                                                .schemaMetadata(ConfluentSchemaMetadata.parse(new io.confluent.kafka.schemaregistry.client.SchemaMetadata(7, 1, "")))
                                                .genericRecord(message)
                                                .build();
    final ProtobufSerializer<EnrichedRecord> serializer = new ProtobufSerializer<>();
    serializer.configure(Map.of(), false);
    final byte[] bytes = serializer.serialize("topic", record);
    Assertions.assertThat(bytes[0]).isEqualTo((byte) 0);
    Assertions.assertThat(ByteBuffer.wrap(bytes, 1, Integer.BYTES).getInt()).isEqualTo(7);

    final EnrichedRecord withoutMetadata = EnrichedRecord.builder().genericRecord(message).build();
    Assertions.assertThatThrownBy(() -> serializer.serialize("topic", withoutMetadata)).isInstanceOf(SerializationException.class);
  }
}
