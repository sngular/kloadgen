/*
 *  This Source Code Form is subject to the terms of the Mozilla Public
 *  * License, v. 2.0. If a copy of the MPL was not distributed with this
 *  * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.sngular.kloadgen.serializer;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Map;

import lombok.extern.slf4j.Slf4j;
import org.apache.avro.generic.GenericDatumWriter;
import org.apache.avro.generic.GenericRecord;
import org.apache.avro.io.EncoderFactory;
import org.apache.kafka.common.errors.SerializationException;
import org.apache.kafka.common.header.Headers;

import org.apache.kafka.common.serialization.Serializer;

@Slf4j
public class AvroSerializer<T extends EnrichedRecord> implements Serializer<T> {

  private Map<String, ?> configs = Map.of();

  public AvroSerializer() {
    AvroSerializersUtil.setupLogicalTypesConversion();
  }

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
        final long schemaId = codec.resolveId(data.getSchemaMetadata());
        codec.writeHeader(headers, schemaId);

        final var byteArrayOutputStream = new ByteArrayOutputStream();
        byteArrayOutputStream.write(codec.encodePayloadPrefix(schemaId));
        final GenericRecord genericRecord = (GenericRecord) data.getGenericRecord();
        final var binaryEncoder = EncoderFactory.get().binaryEncoder(byteArrayOutputStream, null);
        final var datumWriter = new GenericDatumWriter<>(genericRecord.getSchema());
        datumWriter.write(genericRecord, binaryEncoder);
        binaryEncoder.flush();

        result = byteArrayOutputStream.toByteArray();
        log.debug("serialized {} bytes", result.length);
      }
      return result;
    } catch (final IOException | RuntimeException ex) {
      throw new SerializationException(
          "Can't serialize data='" + data + "' for topic='" + topic + "'", ex);
    }
  }
}
