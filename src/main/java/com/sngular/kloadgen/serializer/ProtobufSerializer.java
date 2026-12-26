/*
 *  This Source Code Form is subject to the terms of the Mozilla Public
 *  * License, v. 2.0. If a copy of the MPL was not distributed with this
 *  * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.sngular.kloadgen.serializer;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

import com.google.protobuf.Descriptors.Descriptor;
import com.google.protobuf.DynamicMessage;
import io.confluent.kafka.schemaregistry.protobuf.MessageIndexes;
import io.confluent.kafka.schemaregistry.protobuf.ProtobufSchema;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.common.errors.SerializationException;
import org.apache.kafka.common.header.Headers;

import org.apache.kafka.common.serialization.Serializer;


@Slf4j
public class ProtobufSerializer<T extends EnrichedRecord> implements Serializer<T> {

  private static final Map<Descriptor, MessageIndexes> INDEXES_CACHE = new ConcurrentHashMap<>();

  private Map<String, ?> configs = Map.of();

  @Override
  public void configure(final Map<String, ?> configs, final boolean isKey) {
    this.configs = configs == null ? Map.of() : Map.copyOf(configs);
  }

  @Override
  public final byte[] serialize(final String topic, final T data) {
    return serialize(topic, null, data);
  }

  @Override
  public final byte[] serialize(final String topic, final Headers headers, final T data) {
    try {
      byte[] result = null;

      if (data != null) {
        log.debug("data='{}'", data);

        final SchemaIdCodec codec = SchemaIdCodec.forRecord(configs, false, data);
        final long schemaId = codec.resolveId(Objects.requireNonNull(data.getSchemaMetadata(), "Missing schema metadata"));
        codec.writeHeader(headers, schemaId);

        final DynamicMessage dynamicMessage = (DynamicMessage) data.getGenericRecord();
        final Descriptor descriptor = dynamicMessage.getDescriptorForType();
        final MessageIndexes indexes = indexesFor(descriptor);

        final ByteArrayOutputStream byteArrayOutputStream = new ByteArrayOutputStream();
        byteArrayOutputStream.write(codec.encodePayloadPrefix(schemaId));
        byteArrayOutputStream.write(indexes.toByteArray());
        dynamicMessage.writeTo(byteArrayOutputStream);
        result = byteArrayOutputStream.toByteArray();
        log.debug("serialized {} bytes", result.length);
      }
      return result;
    } catch (final IOException | RuntimeException ex) {
      throw new SerializationException("Can't serialize data='" + data + "' for topic='" + topic + "'", ex);
    }
  }

  private static MessageIndexes indexesFor(final Descriptor descriptor) {
    return INDEXES_CACHE.computeIfAbsent(descriptor, key -> {
      final ProtobufSchema schema = new ProtobufSchema(descriptor);
      return schema.toMessageIndexes(descriptor.getFullName());
    });
  }
}
