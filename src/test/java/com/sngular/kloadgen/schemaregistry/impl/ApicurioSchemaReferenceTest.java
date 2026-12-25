/*
 *  This Source Code Form is subject to the terms of the Mozilla Public
 *  * License, v. 2.0. If a copy of the MPL was not distributed with this
 *  * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.sngular.kloadgen.schemaregistry.impl;

import java.io.ByteArrayInputStream;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.List;

import com.sngular.kloadgen.schemaregistry.adapter.impl.ApicurioAbstractParsedSchemaMetadata;
import com.sngular.kloadgen.schemaregistry.adapter.impl.ApicurioSchemaMetadata;
import com.sngular.kloadgen.schemaregistry.adapter.impl.BaseParsedSchema;
import com.sngular.kloadgen.schemaregistry.adapter.impl.BaseSchemaMetadata;
import io.apicurio.registry.rest.client.RegistryClient;
import io.apicurio.registry.rest.v2.beans.ArtifactMetaData;
import io.apicurio.registry.rest.v2.beans.ArtifactReference;
import io.apicurio.registry.rest.v2.beans.ArtifactSearchResults;
import io.apicurio.registry.rest.v2.beans.SearchedArtifact;
import io.apicurio.registry.types.ArtifactState;
import org.apache.avro.Schema;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

class ApicurioSchemaReferenceTest {

  private static final String STUDENT = "{\"type\":\"record\",\"namespace\":\"com.example\",\"name\":\"Student\","
      + "\"fields\":[{\"name\":\"name\",\"type\":\"string\"},{\"name\":\"age\",\"type\":\"int\"}]}";

  private static final String ADDRESS = "{\"type\":\"record\",\"namespace\":\"com.example\",\"name\":\"Address\","
      + "\"fields\":[{\"name\":\"name\",\"type\":\"string\"},{\"name\":\"student\",\"type\":\"com.example.Student\"}]}";

  private static ArtifactMetaData meta(final String id, final long globalId, final String type) {
    final ArtifactMetaData metadata = new ArtifactMetaData();
    metadata.setId(id);
    metadata.setGroupId("default");
    metadata.setGlobalId(globalId);
    metadata.setType(type);
    metadata.setState(ArtifactState.ENABLED);
    metadata.setVersion("1");
    return metadata;
  }

  private static SearchedArtifact searched(final String id, final String type) {
    final SearchedArtifact searched = new SearchedArtifact();
    searched.setId(id);
    searched.setGroupId("default");
    searched.setType(type);
    searched.setState(ArtifactState.ENABLED);
    return searched;
  }

  private ApicurioSchemaRegistry registryWithMockClient(final RegistryClient client) throws Exception {
    final ApicurioSchemaRegistry registry = new ApicurioSchemaRegistry();
    final Field field = ApicurioSchemaRegistry.class.getDeclaredField("schemaRegistryClient");
    field.setAccessible(true);
    field.set(registry, client);
    return registry;
  }

  @Test
  void resolvesAvroReferencesWhenLoadingSchemaFromApicurio() throws Exception {
    final RegistryClient client = Mockito.mock(RegistryClient.class);
    final ArtifactSearchResults searchResults = new ArtifactSearchResults();
    searchResults.setArtifacts(List.of(searched("Address", "AVRO")));
    searchResults.setCount(1);

    Mockito.when(client.searchArtifacts(Mockito.isNull(), Mockito.isNull(), Mockito.isNull(), Mockito.isNull(), Mockito.isNull(),
                                        Mockito.isNull(), Mockito.isNull(), Mockito.isNull(), Mockito.isNull()))
           .thenReturn(searchResults);
    Mockito.when(client.getArtifactMetaData("default", "Address")).thenReturn(meta("Address", 2L, "AVRO"));
    Mockito.when(client.getArtifactMetaData("default", "Student")).thenReturn(meta("Student", 1L, "AVRO"));
    Mockito.when(client.getContentByGlobalId(2L)).thenReturn(new ByteArrayInputStream(ADDRESS.getBytes(StandardCharsets.UTF_8)));
    Mockito.when(client.getContentByGlobalId(1L)).thenReturn(new ByteArrayInputStream(STUDENT.getBytes(StandardCharsets.UTF_8)));
    final ArtifactReference reference = new ArtifactReference("default", "Student", "1", "Student.avsc");
    Mockito.when(client.getArtifactReferencesByGlobalId(2L)).thenReturn(List.of(reference));
    Mockito.when(client.getArtifactReferencesByGlobalId(1L)).thenReturn(List.of());

    final ApicurioSchemaRegistry registry = registryWithMockClient(client);
    final BaseParsedSchema<ApicurioAbstractParsedSchemaMetadata> parsed = registry.getSchemaBySubject("Address");
    final ApicurioAbstractParsedSchemaMetadata metadata = parsed.getParsedSchemaAdapter();
    Assertions.assertThat(metadata.getType()).isEqualTo("AVRO");
    final Schema schema = (Schema) metadata.getSchema();
    Assertions.assertThat(schema.getField("student").schema().getFullName()).isEqualTo("com.example.Student");
    Assertions.assertThat(schema.getField("student").schema().getFields()).hasSize(2);
  }

  @Test
  void resolvesAvroReferencesWhenLoadingSchemaByIdFromApicurio() throws Exception {
    final RegistryClient client = Mockito.mock(RegistryClient.class);
    Mockito.when(client.getContentByGlobalId(2L)).thenReturn(new ByteArrayInputStream(ADDRESS.getBytes(StandardCharsets.UTF_8)));
    Mockito.when(client.getContentByGlobalId(1L)).thenReturn(new ByteArrayInputStream(STUDENT.getBytes(StandardCharsets.UTF_8)));
    Mockito.when(client.getArtifactMetaData("default", "Student")).thenReturn(meta("Student", 1L, "AVRO"));
    Mockito.when(client.getArtifactReferencesByGlobalId(2L)).thenReturn(List.of(new ArtifactReference("default", "Student", "1", "Student.avsc")));
    Mockito.when(client.getArtifactReferencesByGlobalId(1L)).thenReturn(List.of());

    final ApicurioSchemaRegistry registry = registryWithMockClient(client);
    final BaseSchemaMetadata<ApicurioSchemaMetadata> metadata = new BaseSchemaMetadata<>(new ApicurioSchemaMetadata(meta("Address", 2L, "AVRO")));
    final BaseParsedSchema<ApicurioAbstractParsedSchemaMetadata> parsed = registry.getSchemaBySubjectAndId("Address", metadata);
    final Schema schema = (Schema) parsed.getParsedSchemaAdapter().getSchema();
    Assertions.assertThat(schema.getField("student").schema().getFullName()).isEqualTo("com.example.Student");
  }
}
