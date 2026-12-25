package com.sngular.kloadgen.schemaregistry.impl;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import com.google.protobuf.Message;
import com.sngular.kloadgen.common.SchemaRegistryEnum;
import com.sngular.kloadgen.common.SchemaTypeEnum;
import com.sngular.kloadgen.exception.KLoadGenException;
import com.sngular.kloadgen.schemaregistry.SchemaRegistryAdapter;
import com.sngular.kloadgen.schemaregistry.SchemaRegistryFactory;
import com.sngular.kloadgen.schemaregistry.adapter.impl.ApicurioAbstractParsedSchemaMetadata;
import com.sngular.kloadgen.schemaregistry.adapter.impl.ApicurioSchemaMetadata;
import com.sngular.kloadgen.schemaregistry.adapter.impl.BaseParsedSchema;
import com.sngular.kloadgen.schemaregistry.adapter.impl.BaseSchemaMetadata;
import com.sngular.kloadgen.schemaregistry.adapter.impl.SchemaMetadataAdapter;
import io.apicurio.registry.resolver.SchemaParser;
import io.apicurio.registry.rest.client.RegistryClient;
import io.apicurio.registry.rest.client.exception.RestClientException;
import io.apicurio.registry.rest.v2.beans.ArtifactMetaData;
import io.apicurio.registry.rest.v2.beans.ArtifactReference;
import io.apicurio.registry.rest.v2.beans.ArtifactSearchResults;
import io.apicurio.registry.rest.v2.beans.SearchedArtifact;
import io.apicurio.registry.serde.SerdeConfig;
import io.apicurio.registry.serde.avro.AvroSchemaParser;
import io.apicurio.registry.serde.jsonschema.JsonSchema;
import io.apicurio.registry.serde.jsonschema.JsonSchemaParser;
import io.apicurio.registry.serde.protobuf.ProtobufSchemaParser;
import io.apicurio.registry.types.ArtifactState;
import io.apicurio.registry.utils.protobuf.schema.ProtobufSchema;
import io.confluent.kafka.schemaregistry.client.rest.entities.SchemaReference;
import org.apache.avro.Schema;

public final class ApicurioSchemaRegistry implements SchemaRegistryAdapter {

  private static final int PAGE_SIZE = 100;

  private RegistryClient schemaRegistryClient;

  public String getSchemaRegistryUrlKey() {
    return SerdeConfig.REGISTRY_URL;
  }

  @Override
  public void setSchemaRegistryClient(final String url, final Map<String, ?> properties) {
    this.schemaRegistryClient = (RegistryClient) SchemaRegistryFactory.getSchemaRegistryClient(SchemaRegistryEnum.APICURIO, url, properties);
  }

  @Override
  public void setSchemaRegistryClient(final Map<String, ?> properties) {
    if (properties == null || properties.get(this.getSchemaRegistryUrlKey()) == null) {
      throw new KLoadGenException("Missing configuration '" + this.getSchemaRegistryUrlKey() + "'");
    }
    final String url = Objects.toString(properties.get(this.getSchemaRegistryUrlKey()), "");
    this.schemaRegistryClient = (RegistryClient) SchemaRegistryFactory.getSchemaRegistryClient(SchemaRegistryEnum.APICURIO, url, properties);
  }

  @Override
  public Collection<String> getAllSubjects() throws KLoadGenException {
    ensureClient();
    final Collection<String> subjects = new ArrayList<>();
    try {
      int offset = 0;
      while (true) {
        final List<SearchedArtifact> artifacts = searchArtifacts(offset);
        for (final SearchedArtifact searchedArtifact : artifacts) {
          if (ArtifactState.ENABLED.equals(searchedArtifact.getState())) {
            subjects.add(searchedArtifact.getId());
          }
        }
        if (artifacts.size() < PAGE_SIZE) {
          break;
        }
        offset += PAGE_SIZE;
      }
      return subjects;
    } catch (final RestClientException e) {
      throw new KLoadGenException(e.getMessage(), e);
    }
  }

  @Override
  public BaseSchemaMetadata<ApicurioSchemaMetadata> getLatestSchemaMetadata(final String artifactId) throws KLoadGenException {
    ensureClient();
    try {
      final SearchedArtifact searchedArtifact = getLastestSearchedArtifact(artifactId);
      final ArtifactMetaData artifactMetaData = this.schemaRegistryClient.getArtifactMetaData(searchedArtifact.getGroupId(), searchedArtifact.getId());
      final List<SchemaReference> references = toSchemaReferences(artifactMetaData.getGlobalId());
      return new BaseSchemaMetadata<>(new ApicurioSchemaMetadata(artifactMetaData, references));
    } catch (final RestClientException e) {
      throw new KLoadGenException(e.getMessage(), e);
    }
  }

  @Override
  public BaseParsedSchema<ApicurioAbstractParsedSchemaMetadata> getSchemaBySubject(final String artifactId) {
    ensureClient();
    final ApicurioAbstractParsedSchemaMetadata metadata = new ApicurioAbstractParsedSchemaMetadata();
    try {
      final SearchedArtifact searchedArtifact = getLastestSearchedArtifact(artifactId);
      final ArtifactMetaData artifactMetaData = this.schemaRegistryClient.getArtifactMetaData(searchedArtifact.getGroupId(), searchedArtifact.getId());
      final byte[] content = readContent(this.schemaRegistryClient.getContentByGlobalId(artifactMetaData.getGlobalId()));
      final List<ResolvedReference> references = resolveReferences(artifactMetaData.getGlobalId(), new HashSet<>());
      final String artifactType = normalizeType(searchedArtifact.getType() != null ? searchedArtifact.getType() : artifactMetaData.getType().toString());
      setSchemaBySchemaType(metadata, content, artifactType, references);
      metadata.setType(artifactType);
      return new BaseParsedSchema<>(metadata);
    } catch (final IOException | RestClientException e) {
      throw new KLoadGenException(e.getMessage(), e);
    }
  }

  private List<SchemaReference> toSchemaReferences(final long globalId) {
    try {
      final List<ArtifactReference> references = this.schemaRegistryClient.getArtifactReferencesByGlobalId(globalId);
      final List<SchemaReference> result = new ArrayList<>();
      for (final ArtifactReference reference : references) {
        result.add(new SchemaReference(reference.getName(), reference.getArtifactId(), parseVersion(reference.getVersion())));
      }
      return result;
    } catch (final RestClientException e) {
      return List.of();
    }
  }

  private int parseVersion(final String version) {
    try {
      return version == null ? -1 : Integer.parseInt(version);
    } catch (final NumberFormatException ex) {
      return -1;
    }
  }

  private List<ResolvedReference> resolveReferences(final long globalId, final Set<Long> visited) throws IOException, RestClientException {
    final List<ResolvedReference> result = new ArrayList<>();
    if (!visited.add(globalId)) {
      return result;
    }
    final List<ArtifactReference> references;
    try {
      references = this.schemaRegistryClient.getArtifactReferencesByGlobalId(globalId);
    } catch (final RuntimeException ex) {
      return result;
    }
    for (final ArtifactReference reference : references) {
      final ArtifactMetaData meta = this.schemaRegistryClient.getArtifactMetaData(reference.getGroupId(), reference.getArtifactId());
      result.addAll(resolveReferences(meta.getGlobalId(), visited));
      final byte[] content = readContent(this.schemaRegistryClient.getContentByGlobalId(meta.getGlobalId()));
      final String name = reference.getName() != null ? reference.getName() : reference.getArtifactId();
      result.add(new ResolvedReference(name, content));
    }
    return result;
  }

  private void setSchemaBySchemaType(
      final ApicurioAbstractParsedSchemaMetadata metadata, final byte[] content, final String artifactType,
      final List<ResolvedReference> references) {
    switch (SchemaTypeEnum.valueOf(artifactType)) {
      case AVRO -> {
        final Schema.Parser parser = new Schema.Parser();
        for (final ResolvedReference reference : references) {
          parser.parse(new String(reference.content(), StandardCharsets.UTF_8));
        }
        final Schema avroSchema = parser.parse(new String(content, StandardCharsets.UTF_8));
        metadata.setSchema(avroSchema);
        metadata.setRawSchema(new String(content, StandardCharsets.UTF_8));
      }
      case PROTOBUF -> {
        final SchemaParser<ProtobufSchema, Message> parser = new ProtobufSchemaParser<>();
        metadata.setSchema(parser.parseSchema(content, new HashMap<>()));
        metadata.setRawSchema(new String(content, StandardCharsets.UTF_8));
      }
      case JSON -> {
        final SchemaParser<JsonSchema, Object> parser = new JsonSchemaParser<>();
        metadata.setSchema(parser.parseSchema(content, new HashMap<>()));
        metadata.setRawSchema(new String(content, StandardCharsets.UTF_8));
      }
      default -> throw new KLoadGenException(String.format("Schema type not supported %s", artifactType));
    }
  }

  @Override
  public BaseParsedSchema<ApicurioAbstractParsedSchemaMetadata> getSchemaBySubjectAndId(
      final String subjectName, final BaseSchemaMetadata<? extends SchemaMetadataAdapter> metadata) {
    ensureClient();
    final ApicurioAbstractParsedSchemaMetadata schema = new ApicurioAbstractParsedSchemaMetadata();
    final SchemaMetadataAdapter schemaMetadataAdapter = metadata.getSchemaMetadataAdapter();
    try {
      final long globalId = resolveGlobalId(schemaMetadataAdapter);
      final byte[] content = readContent(this.schemaRegistryClient.getContentByGlobalId(globalId));
      final List<ResolvedReference> references = resolveReferences(globalId, new HashSet<>());
      final String artifactType = normalizeType(schemaMetadataAdapter.getType() == null ? "AVRO" : schemaMetadataAdapter.getType().toString());
      setSchemaBySchemaType(schema, content, artifactType, references);
      schema.setType(artifactType);
    } catch (final IOException e) {
      throw new KLoadGenException(e.getMessage(), e);
    } catch (final RestClientException e) {
      throw new KLoadGenException(e.getMessage(), e);
    }
    return new BaseParsedSchema<>(schema);
  }

  private long resolveGlobalId(final SchemaMetadataAdapter metadata) {
    final Object globalId = metadata.getGlobalId();
    if (globalId instanceof Number number) {
      return number.longValue();
    }
    if (globalId != null) {
      return Long.parseLong(globalId.toString());
    }
    throw new KLoadGenException("Schema metadata does not contain a global id");
  }

  private String normalizeType(final String artifactType) {
    final String upper = artifactType == null ? "AVRO" : artifactType.trim().toUpperCase(Locale.ROOT);
    if ("JSONSCHEMA".equals(upper) || "JSON_SCHEMA".equals(upper)) {
      return SchemaTypeEnum.JSON.name();
    }
    if ("PROTOBUF".equals(upper) || "AVRO".equals(upper) || "JSON".equals(upper)) {
      return upper;
    }
    throw new KLoadGenException(String.format("Schema type not supported %s", artifactType));
  }

  private byte[] readContent(final InputStream inputStream) throws IOException {
    try (InputStream stream = inputStream) {
      return stream.readAllBytes();
    }
  }

  private List<SearchedArtifact> searchArtifacts(final int offset) {
    final ArtifactSearchResults results;
    if (offset == 0) {
      results = this.schemaRegistryClient.searchArtifacts(null, null, null, null, null, null, null, null, null);
    } else {
      results = this.schemaRegistryClient.searchArtifacts(null, null, null, null, null, null, null, offset, PAGE_SIZE);
    }
    return results.getArtifacts() == null ? List.of() : results.getArtifacts();
  }

  private SearchedArtifact getLastestSearchedArtifact(final String artifactId) {
    SearchedArtifact searchedArtifact = null;
    int offset = 0;
    while (true) {
      final List<SearchedArtifact> artifacts = searchArtifacts(offset);
      for (final SearchedArtifact artifact : artifacts) {
        if (artifact.getId().equals(artifactId) && ArtifactState.ENABLED.equals(artifact.getState())) {
          searchedArtifact = artifact;
        }
      }
      if (searchedArtifact != null || artifacts.size() < PAGE_SIZE) {
        break;
      }
      offset += PAGE_SIZE;
    }
    if (searchedArtifact == null) {
      throw new KLoadGenException(String.format("Does not exist any enabled artifact registered with id %s", artifactId));
    }
    return searchedArtifact;
  }

  private void ensureClient() {
    if (schemaRegistryClient == null) {
      throw new KLoadGenException("Schema registry client is not configured");
    }
  }

  private record ResolvedReference(String name, byte[] content) {
  }
}
