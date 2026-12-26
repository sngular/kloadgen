/*
 *  This Source Code Form is subject to the terms of the Mozilla Public
 *  * License, v. 2.0. If a copy of the MPL was not distributed with this
 *  * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.sngular.kloadgen.serializer;

import java.nio.charset.StandardCharsets;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.common.errors.SerializationException;
import org.apache.kafka.common.header.Headers;
import org.apache.kafka.common.serialization.Serializer;

@Slf4j
public class GenericJsonRecordSerializer<T extends ObjectNode> implements Serializer<T> {

  private static final ObjectMapper MAPPER = new ObjectMapper();

  @Override
  public final byte[] serialize(final String topic, final T data) {
    return serialize(topic, null, data);
  }

  @Override
  public final byte[] serialize(final String topic, final Headers headers, final T data) {
    if (data == null) {
      return null;
    }
    try {
      return MAPPER.writeValueAsString(data).getBytes(StandardCharsets.UTF_8);
    } catch (final JsonProcessingException ex) {
      log.error("Serialization error", ex);
      throw new SerializationException("Serialization error for topic '" + topic + "'", ex);
    }
  }
}
