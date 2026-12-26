package com.sngular.kloadgen.schemaregistry.impl;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Locale;
import java.util.Map;

import com.sngular.kloadgen.common.SchemaRegistryEnum;
import com.sngular.kloadgen.common.SchemaTypeEnum;
import com.sngular.kloadgen.exception.KLoadGenException;
import com.sngular.kloadgen.parsedschema.AbstractParsedSchema;
import com.sngular.kloadgen.parsedschema.AvroParsedSchema;
import com.sngular.kloadgen.parsedschema.JsonParsedSchema;
import com.sngular.kloadgen.parsedschema.ProtobufParsedSchema;
import com.sngular.kloadgen.schemaregistry.SchemaRegistryAdapter;
import com.sngular.kloadgen.schemaregistry.SchemaRegistryFactory;
import com.sngular.kloadgen.schemaregistry.adapter.impl.BaseSchemaMetadata;
import com.sngular.kloadgen.schemaregistry.adapter.impl.ConfluentSchemaMetadata;
import com.sngular.kloadgen.schemaregistry.adapter.impl.SchemaMetadataAdapter;
import com.squareup.wire.schema.internal.parser.ProtoFileElement;
import io.confluent.kafka.schemaregistry.ParsedSchema;
import io.confluent.kafka.schemaregistry.client.SchemaRegistryClient;
import io.confluent.kafka.schemaregistry.client.rest.exceptions.RestClientException;
import io.confluent.kafka.serializers.AbstractKafkaSchemaSerDeConfig;
import lombok.extern.slf4j.Slf4j;
import org.apache.avro.Schema;

@Slf4j
public final class ConfluentSchemaRegistry implements SchemaRegistryAdapter {

  private SchemaRegistryClient schemaRegistryClient;

  @Override
  public String getSchemaRegistryUrlKey() {
    return AbstractKafkaSchemaSerDeConfig.SCHEMA_REGISTRY_URL_CONFIG;
  }

  @Override
  public void setSchemaRegistryClient(final String url, final Map<String, ?> properties) {
    this.schemaRegistryClient = (SchemaRegistryClient) SchemaRegistryFactory.getSchemaRegistryClient(SchemaRegistryEnum.CONFLUENT, url, properties);
  }

  @Override
  public void setSchemaRegistryClient(final Map<String, ?> properties) {
    if (properties == null || properties.get(this.getSchemaRegistryUrlKey()) == null) {
      throw new KLoadGenException("Missing configuration '" + this.getSchemaRegistryUrlKey() + "'");
    }
    final String url = properties.get(this.getSchemaRegistryUrlKey()).toString();
    setSchemaRegistryClient(url, properties);
  }

  @Override
  public Collection<String> getAllSubjects() {
    ensureClient();
    try {
      return new ArrayList<>(this.schemaRegistryClient.getAllSubjects());
    } catch (RestClientException | IOException e) {
      throw new KLoadGenException(e.getMessage(), e);
    }
  }

  @Override
  public BaseSchemaMetadata<ConfluentSchemaMetadata> getLatestSchemaMetadata(final String subjectName) {
    ensureClient();
    try {
      final SchemaMetadataAdapter schemaMetadataAdapter = ConfluentSchemaMetadata.parse(this.schemaRegistryClient.getLatestSchemaMetadata(subjectName));
      return new BaseSchemaMetadata(schemaMetadataAdapter);
    } catch (RestClientException | IOException e) {
      throw new KLoadGenException(e.getMessage(), e);
    }
  }

  @Override
  public AbstractParsedSchema<?> getSchemaBySubject(final String subjectName) {
    ensureClient();
    try {
      final ConfluentSchemaMetadata schemaMetadata = ConfluentSchemaMetadata.parse(this.schemaRegistryClient.getLatestSchemaMetadata(subjectName));
      final ParsedSchema parsedSchema = this.schemaRegistryClient.getSchemaBySubjectAndId(subjectName, schemaMetadata.getId());
      return extractSchema(parsedSchema, subjectName, schemaMetadata.getSchemaType());
    } catch (RestClientException | IOException e) {
      throw new KLoadGenException(e.getMessage(), e);
    }
  }

  @Override
  public AbstractParsedSchema<?> getSchemaBySubjectAndId(final String subjectName,
      final BaseSchemaMetadata<? extends SchemaMetadataAdapter> metadata) {
    ensureClient();
    try {
      final SchemaMetadataAdapter schemaMetadataAdapter = metadata.getSchemaMetadataAdapter();
      final ParsedSchema parsedSchema = this.schemaRegistryClient.getSchemaBySubjectAndId(subjectName, schemaMetadataAdapter.getGlobalId());
      return extractSchema(parsedSchema, subjectName, schemaMetadataAdapter.getType());
    } catch (RestClientException | IOException e) {
      throw new KLoadGenException(e.getMessage(), e);
    }
  }

  private AbstractParsedSchema<?> extractSchema(final ParsedSchema parsedSchema, final String schemaName, final String schemaType) {
    return switch (SchemaTypeEnum.valueOf(normalizeType(schemaType))) {
      case AVRO -> new AvroParsedSchema(schemaName, (Schema) parsedSchema.rawSchema());
      case PROTOBUF -> new ProtobufParsedSchema(schemaName, (ProtoFileElement) parsedSchema.rawSchema());
      case JSON -> new JsonParsedSchema(schemaName, parsedSchema.rawSchema().toString());
    };
  }

  private String normalizeType(final String schemaType) {
    final String upper = schemaType == null ? "AVRO" : schemaType.trim().toUpperCase(Locale.ROOT);
    if ("JSONSCHEMA".equals(upper) || "JSON_SCHEMA".equals(upper)) {
      return SchemaTypeEnum.JSON.name();
    }
    if ("AVRO".equals(upper) || "JSON".equals(upper) || "PROTOBUF".equals(upper)) {
      return upper;
    }
    throw new KLoadGenException(String.format("Schema type not supported %s", schemaType));
  }

  private void ensureClient() {
    if (schemaRegistryClient == null) {
      throw new KLoadGenException("Schema registry client is not configured");
    }
  }
}
