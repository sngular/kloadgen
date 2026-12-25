/*
 *  This Source Code Form is subject to the terms of the Mozilla Public
 *  * License, v. 2.0. If a copy of the MPL was not distributed with this
 *  * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.sngular.kloadgen.serializer;

import java.io.IOException;
import java.util.Map;

import com.sngular.kloadgen.util.PropsKeysHelper;
import lombok.extern.slf4j.Slf4j;
import org.apache.avro.Schema;
import org.apache.avro.generic.GenericDatumReader;
import org.apache.avro.io.DecoderFactory;
import org.apache.kafka.common.errors.SerializationException;
import org.apache.kafka.common.header.Headers;

import org.apache.kafka.common.serialization.Deserializer;

@Slf4j
public class AvroDeserializer implements Deserializer<Object> {

  private final ThreadLocal<Boolean> isKey = ThreadLocal.withInitial(() -> Boolean.FALSE);

  private Map<String, ?> configs = Map.of();

  private SchemaIdCodec codec;

  @Override
  public final void configure(final Map<String, ?> configs, final boolean isKey) {
    this.configs = configs == null ? Map.of() : Map.copyOf(configs);
    this.isKey.set(isKey);
    this.codec = SchemaIdCodec.fromConfig(this.configs, isKey);
  }

  @Override
  public final Object deserialize(final String topic, final byte[] data) {
    return deserialize(topic, null, data);
  }

  @Override
  public final Object deserialize(final String topic, final Headers headers, final byte[] data) {
    if (data == null) {
      return null;
    }

    final String schemaString = (String) (Boolean.TRUE.equals(isKey.get()) ? configs.get(PropsKeysHelper.KEY_SCHEMA) : configs.get(PropsKeysHelper.VALUE_SCHEMA));
    if (schemaString == null || schemaString.isEmpty()) {
      throw new SerializationException("Error deserializing AVRO message - null schema");
    }

    try {
      final var parser = new Schema.Parser();
      final var avroSchema = parser.parse(schemaString);
      final byte[] payload = (codec == null ? SchemaIdCodec.fromConfig(configs, isKey.get()) : codec).decodePayload(data, headers);
      final var reader = new GenericDatumReader<>(avroSchema);
      final var decoder = DecoderFactory.get().binaryDecoder(payload, null);
      return reader.read(null, decoder);
    } catch (final IOException | RuntimeException ex) {
      throw new SerializationException("Error deserializing Avro message", ex);
    }
  }

  @Override
  public void close() {
    isKey.remove();
  }
}
