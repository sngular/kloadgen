/*
 *  This Source Code Form is subject to the terms of the Mozilla Public
 *  * License, v. 2.0. If a copy of the MPL was not distributed with this
 *  * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.sngular.kloadgen.serializer;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

import com.sngular.kloadgen.schemaregistry.adapter.impl.SchemaMetadataAdapter;
import io.apicurio.registry.serde.SerdeConfig;
import io.apicurio.registry.serde.SerdeHeaders;
import org.apache.kafka.common.header.Headers;

/**
 * Encodes and decodes the schema id prefix used by Confluent and Apicurio serializers.
 */
public final class SchemaIdCodec {

  public enum Mode {
    CONFLUENT_4_BYTES,
    APICURIO_8_BYTES,
    APICURIO_4_BYTES,
    APICURIO_HEADERS
  }

  public static final byte MAGIC_BYTE = 0x0;

  private static final String CONFLUENT_URL_KEY = "schema.registry.url";

  private static final String APICURIO_LEGACY_ID_HANDLER = "Legacy4ByteIdHandler";

  private static final String APICURIO_COMPATIBILITY_KEY = "apicurio.avro.confluent.compatibility";

  private final Mode mode;

  private final boolean isKey;

  private SchemaIdCodec(final Mode mode, final boolean isKey) {
    this.mode = mode;
    this.isKey = isKey;
  }

  public static SchemaIdCodec fromConfig(final Map<String, ?> configs, final boolean isKey) {
    final Map<String, ?> safeConfigs = Objects.requireNonNullElse(configs, Map.of());
    final boolean apicurioConfigured = safeConfigs.containsKey(SerdeConfig.REGISTRY_URL)
        || safeConfigs.keySet().stream().anyMatch(key -> key != null && key.toLowerCase(Locale.ROOT).startsWith("apicurio."));
    if (apicurioConfigured) {
      final boolean headersEnabled = parseBoolean(safeConfigs.get(SerdeConfig.ENABLE_HEADERS), SerdeConfig.ENABLE_HEADERS_DEFAULT);
      if (headersEnabled) {
        return new SchemaIdCodec(Mode.APICURIO_HEADERS, isKey);
      }
      final String idHandler = Objects.toString(safeConfigs.get(SerdeConfig.ID_HANDLER), "");
      final boolean useFourBytes = idHandler.contains(APICURIO_LEGACY_ID_HANDLER)
          || parseBoolean(safeConfigs.get(SerdeConfig.ENABLE_CONFLUENT_ID_HANDLER), false)
          || parseBoolean(safeConfigs.get(APICURIO_COMPATIBILITY_KEY), false);
      return new SchemaIdCodec(useFourBytes ? Mode.APICURIO_4_BYTES : Mode.APICURIO_8_BYTES, isKey);
    }
    return new SchemaIdCodec(Mode.CONFLUENT_4_BYTES, isKey);
  }

  public static SchemaIdCodec forRecord(final Map<String, ?> configs, final boolean isKey, final EnrichedRecord record) {
    if (configs != null && !configs.isEmpty()) {
      return fromConfig(configs, isKey);
    }
    final SchemaMetadataAdapter metadata = record == null ? null : record.getSchemaMetadata();
    final Object globalId = metadata == null ? null : metadata.getGlobalId();
    return new SchemaIdCodec(globalId instanceof Long ? Mode.APICURIO_8_BYTES : Mode.CONFLUENT_4_BYTES, isKey);
  }

  public static boolean isApicurioHeaderMode(final Map<String, ?> configs) {
    return fromConfig(configs, false).getMode() == Mode.APICURIO_HEADERS;
  }

  public Mode getMode() {
    return mode;
  }

  public boolean writesHeaderInPayload() {
    return mode != Mode.APICURIO_HEADERS;
  }

  public int idSize() {
    return switch (mode) {
      case CONFLUENT_4_BYTES, APICURIO_4_BYTES -> 4;
      case APICURIO_8_BYTES -> 8;
      case APICURIO_HEADERS -> 0;
      default -> throw new IllegalStateException("Unsupported codec mode: " + mode);
    };
  }

  public long resolveId(final SchemaMetadataAdapter metadata) {
    final Object id = metadata.getGlobalId();
    if (id instanceof Number number) {
      return number.longValue();
    }
    if (id == null) {
      throw new IllegalArgumentException("Schema metadata does not contain a numeric global id");
    }
    final String value = id.toString();
    try {
      return Long.parseLong(value);
    } catch (final NumberFormatException ex) {
      throw new IllegalArgumentException("Unsupported non numeric schema id: " + value, ex);
    }
  }

  public byte[] encodePayloadPrefix(final long id) {
    return switch (mode) {
      case APICURIO_HEADERS -> new byte[0];
      case CONFLUENT_4_BYTES, APICURIO_4_BYTES -> ByteBuffer.allocate(1 + Integer.BYTES).put(MAGIC_BYTE).putInt((int) id).array();
      case APICURIO_8_BYTES -> ByteBuffer.allocate(1 + Long.BYTES).put(MAGIC_BYTE).putLong(id).array();
      default -> throw new IllegalStateException("Unsupported codec mode: " + mode);
    };
  }

  public void writeHeader(final Headers headers, final long id) {
    if (mode == Mode.APICURIO_HEADERS && headers != null) {
      final String headerName = isKey ? SerdeHeaders.HEADER_KEY_GLOBAL_ID : SerdeHeaders.HEADER_VALUE_GLOBAL_ID;
      headers.remove(headerName);
      headers.add(headerName, ByteBuffer.allocate(Long.BYTES).putLong(id).array());
    }
  }

  public byte[] decodePayload(final byte[] payload, final Headers headers) {
    final byte[] safePayload = Objects.requireNonNullElse(payload, new byte[0]);
    if (mode == Mode.APICURIO_HEADERS) {
      return safePayload;
    }
    final int offset = 1 + idSize();
    if (safePayload.length < offset) {
      throw new IllegalArgumentException("Invalid serialized payload: expected at least " + offset + " header bytes");
    }
    if (safePayload[0] != MAGIC_BYTE) {
      throw new IllegalArgumentException("Unknown magic byte!");
    }
    final byte[] result = new byte[safePayload.length - offset];
    System.arraycopy(safePayload, offset, result, 0, result.length);
    return result;
  }

  public long readHeader(final Headers headers) {
    if (mode != Mode.APICURIO_HEADERS || headers == null) {
      return -1L;
    }
    final String headerName = isKey ? SerdeHeaders.HEADER_KEY_GLOBAL_ID : SerdeHeaders.HEADER_VALUE_GLOBAL_ID;
    final var header = headers.lastHeader(headerName);
    if (header == null || header.value() == null || header.value().length < Long.BYTES) {
      return -1L;
    }
    return ByteBuffer.wrap(header.value()).getLong();
  }

  private static boolean parseBoolean(final Object value, final boolean defaultValue) {
    if (value == null) {
      return defaultValue;
    }
    if (value instanceof Boolean bool) {
      return bool;
    }
    final String text = value.toString().trim();
    if (text.isEmpty()) {
      return defaultValue;
    }
    return "true".equalsIgnoreCase(text) || "yes".equalsIgnoreCase(text) || "1".equals(text);
  }

  public static String decodeUtf8(final byte[] value) {
    return new String(value, StandardCharsets.UTF_8);
  }
}
