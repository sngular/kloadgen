package com.sngular.kloadgen.schemaregistry;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.sngular.kloadgen.common.SchemaRegistryEnum;
import com.sngular.kloadgen.util.JMeterHelper;
import io.apicurio.registry.rest.client.RegistryClient;
import io.apicurio.registry.rest.client.RegistryClientFactory;
import io.confluent.kafka.schemaregistry.avro.AvroSchemaProvider;
import io.confluent.kafka.schemaregistry.client.CachedSchemaRegistryClient;
import io.confluent.kafka.schemaregistry.json.JsonSchemaProvider;
import io.confluent.kafka.schemaregistry.protobuf.ProtobufSchemaProvider;
import org.apache.commons.lang3.StringUtils;

public final class SchemaRegistryFactory {

  private SchemaRegistryFactory() {
  }

  public static Object getSchemaRegistryClient(final SchemaRegistryEnum typeEnum, final String url, final Map<String, ?> properties) {
    final String resolvedUrl = JMeterHelper.checkPropertyOrVariable(url);
    if (StringUtils.isBlank(resolvedUrl)) {
      throw new IllegalArgumentException("Schema registry URL is empty");
    }
    return switch (typeEnum) {
      case APICURIO -> createApicurioClient(resolvedUrl, properties);
      case CONFLUENT -> new CachedSchemaRegistryClient(List.of(resolvedUrl), 1000,
                                                       List.of(new AvroSchemaProvider(), new JsonSchemaProvider(), new ProtobufSchemaProvider()),
                                                       properties == null ? Map.of() : properties);
    };
  }

  private static RegistryClient createApicurioClient(final String url, final Map<String, ?> properties) {
    final Map<String, Object> config = new HashMap<>();
    if (properties != null) {
      properties.forEach((key, value) -> {
        if (key != null && value != null) {
          config.put(key, value);
        }
      });
    }
    return RegistryClientFactory.create(url, config);
  }
}
