/*
 *  This Source Code Form is subject to the terms of the Mozilla Public
 *  * License, v. 2.0. If a copy of the MPL was not distributed with this
 *  * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.sngular.kloadgen.config.schemaregistry;

import java.util.List;

import com.sngular.kloadgen.exception.KLoadGenException;
import com.sngular.kloadgen.model.PropertyMapping;
import com.sngular.kloadgen.util.SchemaRegistryKeyHelper;
import org.apache.jmeter.threads.JMeterContextService;
import org.apache.jmeter.threads.JMeterVariables;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class SchemaRegistryConfigElementTest {

  @BeforeEach
  void setUp() {
    JMeterContextService.getContext().setVariables(new JMeterVariables());
  }

  @Test
  void iterationStartPropagatesUrlAuthAndSslProperties() {
    final List<PropertyMapping> properties = List.of(
        PropertyMapping.builder().propertyName(SchemaRegistryKeyHelper.SCHEMA_REGISTRY_AUTH_FLAG).propertyValue("YES").build(),
        PropertyMapping.builder().propertyName(SchemaRegistryKeyHelper.SCHEMA_REGISTRY_AUTH_KEY).propertyValue("SSL").build(),
        PropertyMapping.builder().propertyName(SchemaRegistryKeyHelper.SSL_TRUSTSTORE_LOCATION_KEY).propertyValue("truststore.jks").build(),
        PropertyMapping.builder().propertyName(SchemaRegistryKeyHelper.SSL_TRUSTSTORE_PASSWORD_KEY).propertyValue("changeit").build());
    final SchemaRegistryConfigElement element = new SchemaRegistryConfigElement("Confluent", "https://registry:8443", properties);
    element.iterationStart(null);

    final JMeterVariables variables = JMeterContextService.getContext().getVariables();
    Assertions.assertThat(variables.get(SchemaRegistryKeyHelper.SCHEMA_REGISTRY_NAME)).isEqualTo("Confluent");
    Assertions.assertThat(variables.get(SchemaRegistryKeyHelper.SCHEMA_REGISTRY_URL)).isEqualTo("https://registry:8443");
    Assertions.assertThat(variables.get("schema.registry.url")).isEqualTo("https://registry:8443");
    Assertions.assertThat(variables.get(SchemaRegistryKeyHelper.SCHEMA_REGISTRY_AUTH_KEY)).isEqualTo("SSL");
    Assertions.assertThat(variables.get(SchemaRegistryKeyHelper.SSL_TRUSTSTORE_LOCATION_KEY)).isEqualTo("truststore.jks");
    Assertions.assertThat(variables.get(SchemaRegistryKeyHelper.SCHEMA_REGISTRY_SSL_TRUSTSTORE_LOCATION_KEY)).isEqualTo("truststore.jks");
    Assertions.assertThat(variables.get(SchemaRegistryKeyHelper.SSL_TRUSTSTORE_PASSWORD_KEY)).isEqualTo("changeit");
  }

  @Test
  void iterationStartRejectsBlankRegistryName() {
    final SchemaRegistryConfigElement element = new SchemaRegistryConfigElement("", "https://registry:8443", List.of());
    Assertions.assertThatThrownBy(() -> element.iterationStart(null)).isInstanceOf(KLoadGenException.class).hasMessageContaining("name");
  }
}
