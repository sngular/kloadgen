/*
 *  This Source Code Form is subject to the terms of the Mozilla Public
 *  * License, v. 2.0. If a copy of the MPL was not distributed with this
 *  * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.sngular.kloadgen.config.schemaregistry;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import com.sngular.kloadgen.exception.KLoadGenException;
import com.sngular.kloadgen.model.PropertyMapping;
import com.sngular.kloadgen.schemaregistry.SchemaRegistryAdapter;
import com.sngular.kloadgen.schemaregistry.SchemaRegistryManagerFactory;
import com.sngular.kloadgen.util.JMeterHelper;
import com.sngular.kloadgen.util.ProducerKeysHelper;
import com.sngular.kloadgen.util.SchemaRegistryKeyHelper;
import io.confluent.kafka.schemaregistry.client.SchemaRegistryClientConfig;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.apache.jmeter.config.ConfigTestElement;
import org.apache.jmeter.engine.event.LoopIterationEvent;
import org.apache.jmeter.engine.event.LoopIterationListener;
import org.apache.jmeter.testbeans.TestBean;
import org.apache.jmeter.testelement.property.JMeterProperty;
import org.apache.jmeter.testelement.property.TestElementProperty;
import org.apache.jmeter.threads.JMeterContextService;
import org.apache.jmeter.threads.JMeterVariables;

@Getter
@Setter
@Slf4j
@AllArgsConstructor
@NoArgsConstructor
public class SchemaRegistryConfigElement extends ConfigTestElement implements TestBean, LoopIterationListener {

  private String schemaRegistryName;

  private String schemaRegistryUrl;

  private List<PropertyMapping> schemaRegistryProperties;

  @Override
  public final void iterationStart(final LoopIterationEvent iterEvent) {
    serializeProperties();
  }

  private void serializeProperties() {
    final JMeterVariables jMeterVariables = getThreadContext().getVariables();
    final String registryName = resolveValue(getRegistryName());
    if (StringUtils.isBlank(registryName)) {
      throw new KLoadGenException("Schema registry name is required");
    }
    final String registryUrl = resolveValue(getRegistryUrl());
    if (StringUtils.isBlank(registryUrl)) {
      throw new KLoadGenException("Schema registry URL is required");
    }

    final Map<String, String> schemaProperties = getProperties();
    final SchemaRegistryAdapter schemaRegistryManager = SchemaRegistryManagerFactory.getSchemaRegistry(registryName);
    final var jmeterProperties = JMeterContextService.getContext().getProperties();
    if (jmeterProperties != null) {
      jmeterProperties.setProperty(SchemaRegistryKeyHelper.SCHEMA_REGISTRY_NAME, registryName);
      jmeterProperties.setProperty(SchemaRegistryKeyHelper.SCHEMA_REGISTRY_URL, registryUrl);
      jmeterProperties.setProperty(schemaRegistryManager.getSchemaRegistryUrlKey(), registryUrl);
    }
    jMeterVariables.put(SchemaRegistryKeyHelper.SCHEMA_REGISTRY_NAME, registryName);
    jMeterVariables.put(SchemaRegistryKeyHelper.SCHEMA_REGISTRY_URL, registryUrl);
    jMeterVariables.put(schemaRegistryManager.getSchemaRegistryUrlKey(), registryUrl);
    copySslProperties(schemaProperties, jMeterVariables);

    if (ProducerKeysHelper.FLAG_YES.equalsIgnoreCase(schemaProperties.get(SchemaRegistryKeyHelper.SCHEMA_REGISTRY_AUTH_FLAG))) {
      jMeterVariables.put(SchemaRegistryKeyHelper.SCHEMA_REGISTRY_AUTH_FLAG, ProducerKeysHelper.FLAG_YES);
      final String authMethod = schemaProperties.get(SchemaRegistryKeyHelper.SCHEMA_REGISTRY_AUTH_KEY);
      if (SchemaRegistryKeyHelper.SCHEMA_REGISTRY_AUTH_BASIC_TYPE.equalsIgnoreCase(authMethod)) {
        jMeterVariables.put(SchemaRegistryKeyHelper.SCHEMA_REGISTRY_AUTH_KEY, SchemaRegistryKeyHelper.SCHEMA_REGISTRY_AUTH_BASIC_TYPE);
        jMeterVariables.put(SchemaRegistryClientConfig.BASIC_AUTH_CREDENTIALS_SOURCE, "USER_INFO");
        jMeterVariables.put(SchemaRegistryClientConfig.USER_INFO_CONFIG,
                            schemaProperties.get(SchemaRegistryKeyHelper.SCHEMA_REGISTRY_USERNAME_KEY) + ":"
                            + schemaProperties.get(SchemaRegistryKeyHelper.SCHEMA_REGISTRY_PASSWORD_KEY));
      } else if (SchemaRegistryKeyHelper.SCHEMA_REGISTRY_AUTH_BEARER_TYPE.equalsIgnoreCase(authMethod)) {
        jMeterVariables.put(SchemaRegistryKeyHelper.SCHEMA_REGISTRY_AUTH_KEY, SchemaRegistryKeyHelper.SCHEMA_REGISTRY_AUTH_BEARER_TYPE);
        jMeterVariables.put(SchemaRegistryClientConfig.BEARER_AUTH_CREDENTIALS_SOURCE, "STATIC_TOKEN");
        jMeterVariables.put(SchemaRegistryClientConfig.BEARER_AUTH_TOKEN_CONFIG, schemaProperties.get(SchemaRegistryKeyHelper.SCHEMA_REGISTRY_AUTH_BEARER_KEY));
      } else if (SchemaRegistryKeyHelper.SCHEMA_REGISTRY_AUTH_SSL_TYPE.equalsIgnoreCase(authMethod)) {
        jMeterVariables.put(SchemaRegistryKeyHelper.SCHEMA_REGISTRY_AUTH_KEY, SchemaRegistryKeyHelper.SCHEMA_REGISTRY_AUTH_SSL_TYPE);
      }
    }
  }

  private void copySslProperties(final Map<String, String> schemaProperties, final JMeterVariables variables) {
    copyProperty(schemaProperties, variables, SchemaRegistryKeyHelper.SSL_KEYSTORE_LOCATION_KEY, SchemaRegistryKeyHelper.SCHEMA_REGISTRY_SSL_KEYSTORE_LOCATION_KEY);
    copyProperty(schemaProperties, variables, SchemaRegistryKeyHelper.SSL_KEYSTORE_PASSWORD_KEY, SchemaRegistryKeyHelper.SCHEMA_REGISTRY_SSL_KEYSTORE_PASSWORD_KEY);
    copyProperty(schemaProperties, variables, SchemaRegistryKeyHelper.SSL_TRUSTSTORE_LOCATION_KEY, SchemaRegistryKeyHelper.SCHEMA_REGISTRY_SSL_TRUSTSTORE_LOCATION_KEY);
    copyProperty(schemaProperties, variables, SchemaRegistryKeyHelper.SSL_TRUSTSTORE_PASSWORD_KEY, SchemaRegistryKeyHelper.SCHEMA_REGISTRY_SSL_TRUSTSTORE_PASSWORD_KEY);
  }

  private void copyProperty(
      final Map<String, String> schemaProperties, final JMeterVariables variables, final String standardKey, final String prefixedKey) {
    final String value = StringUtils.isNotBlank(schemaProperties.get(standardKey))
        ? schemaProperties.get(standardKey) : schemaProperties.get(prefixedKey);
    if (StringUtils.isNotBlank(value)) {
      variables.put(standardKey, value);
      variables.put(prefixedKey, value);
    }
  }

  private Map<String, String> getProperties() {
    final Map<String, String> result = new HashMap<>();
    final JMeterProperty property = getProperty(SchemaRegistryConfigElementValue.SCHEMA_REGISTRY_PROPERTIES);
    final Object rawValue = property == null ? null : property.getObjectValue();
    if (rawValue instanceof List<?> properties) {
      for (final Object item : properties) {
        if (item instanceof TestElementProperty testElementProperty && testElementProperty.getObjectValue() instanceof PropertyMapping mapping) {
          result.putAll(fromPropertyMappings(List.of(mapping)));
        } else if (item instanceof PropertyMapping mapping) {
          result.putAll(fromPropertyMappings(List.of(mapping)));
        }
      }
    } else if (Objects.nonNull(this.schemaRegistryProperties)) {
      result.putAll(fromPropertyMappings(this.schemaRegistryProperties));
    }
    return result;
  }

  private Map<String, String> fromPropertyMappings(final List<PropertyMapping> properties) {
    final Map<String, String> propertiesMap = new HashMap<>();
    for (final PropertyMapping propertyMapping : properties) {
      if (propertyMapping != null && StringUtils.isNotBlank(propertyMapping.getPropertyName())) {
        propertiesMap.put(propertyMapping.getPropertyName(), JMeterHelper.checkPropertyOrVariable(propertyMapping.getPropertyValue()));
      }
    }
    return propertiesMap;
  }

  private String getRegistryName() {
    String registryName = getPropertyAsString(SchemaRegistryConfigElementValue.SCHEMA_REGISTRY_NAME);
    if (StringUtils.isBlank(registryName)) {
      registryName = this.schemaRegistryName;
    }
    return registryName;
  }

  private String getRegistryUrl() {
    String registryUrl = getPropertyAsString(SchemaRegistryConfigElementValue.SCHEMA_REGISTRY_URL);
    if (StringUtils.isBlank(registryUrl)) {
      registryUrl = this.schemaRegistryUrl;
    }
    return registryUrl;
  }

  private String resolveValue(final String value) {
    if (StringUtils.isBlank(value)) {
      return value;
    }
    final String resolved = JMeterHelper.checkPropertyOrVariable(value);
    return resolved == null ? value : resolved;
  }
}
