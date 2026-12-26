package com.sngular.kloadgen.schemaregistry;

import com.sngular.kloadgen.common.SchemaRegistryEnum;
import com.sngular.kloadgen.exception.KLoadGenException;
import com.sngular.kloadgen.schemaregistry.impl.ApicurioSchemaRegistry;
import com.sngular.kloadgen.schemaregistry.impl.ConfluentSchemaRegistry;
import org.apache.commons.lang3.StringUtils;

public class SchemaRegistryManagerFactory {

  protected SchemaRegistryManagerFactory() {
  }

  public static SchemaRegistryAdapter getSchemaRegistry(final String registry) {
    if (StringUtils.isBlank(registry)) {
      throw new KLoadGenException("Schema registry name is empty. Supported registries: CONFLUENT, APICURIO");
    }
    try {
      final SchemaRegistryEnum schemaRegistryEnum = SchemaRegistryEnum.valueOf(registry.trim().toUpperCase());
      return switch (schemaRegistryEnum) {
        case CONFLUENT -> new ConfluentSchemaRegistry();
        case APICURIO -> new ApicurioSchemaRegistry();
      };
    } catch (final IllegalArgumentException e) {
      final String logMsg = "Can not parse the registry " + registry + ". Supported registries: CONFLUENT, APICURIO";
      throw new KLoadGenException("Error obtaining the schema registry manager. " + logMsg, e);
    }
  }
}
