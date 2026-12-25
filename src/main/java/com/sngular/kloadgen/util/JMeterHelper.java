/*
 *  This Source Code Form is subject to the terms of the Mozilla Public
 *  * License, v. 2.0. If a copy of the MPL was not distributed with this
 *  * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.sngular.kloadgen.util;

import java.util.HashMap;
import java.util.Map;
import java.util.Properties;

import com.sngular.kloadgen.schemaregistry.SchemaRegistryAdapter;
import com.sngular.kloadgen.schemaregistry.SchemaRegistryManagerFactory;
import com.sngular.kloadgen.schemaregistry.adapter.impl.BaseParsedSchema;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.apache.jmeter.threads.JMeterContextService;

@SuppressWarnings("checkstyle:AbbreviationAsWordInName")
@Slf4j
public final class JMeterHelper {

  private JMeterHelper() {
  }

  public static BaseParsedSchema getParsedSchema(final String subjectName, final Properties properties) {
    String schemaRegistryName = properties == null ? null : properties.getProperty(SchemaRegistryKeyHelper.SCHEMA_REGISTRY_NAME);
    if (StringUtils.isBlank(schemaRegistryName)) {
      schemaRegistryName = SchemaRegistryKeyHelper.SCHEMA_REGISTRY_NAME_DEFAULT;
    }
    final SchemaRegistryAdapter schemaRegistryManager = SchemaRegistryManagerFactory.getSchemaRegistry(schemaRegistryName);

    final Map<String, Object> registryProperties = new HashMap<>();
    if (properties != null) {
      properties.stringPropertyNames().forEach(key -> registryProperties.put(key, properties.getProperty(key)));
    }
    final String urlKey = schemaRegistryManager.getSchemaRegistryUrlKey();
    if (!registryProperties.containsKey(urlKey) && registryProperties.containsKey(SchemaRegistryKeyHelper.SCHEMA_REGISTRY_URL)) {
      registryProperties.put(urlKey, registryProperties.get(SchemaRegistryKeyHelper.SCHEMA_REGISTRY_URL));
    }
    if (schemaRegistryPropertiesEmptyUrlCheck(registryProperties, urlKey)) {
      final Properties jmeterProperties = JMeterContextService.getContext().getProperties();
      if (jmeterProperties != null) {
        final String fallbackUrl = jmeterProperties.getProperty(urlKey, jmeterProperties.getProperty(SchemaRegistryKeyHelper.SCHEMA_REGISTRY_URL));
        if (StringUtils.isNotBlank(fallbackUrl)) {
          registryProperties.put(urlKey, fallbackUrl);
        }
      }
    }
    schemaRegistryManager.setSchemaRegistryClient(registryProperties);
    return schemaRegistryManager.getSchemaBySubject(subjectName);
  }

  private static boolean schemaRegistryPropertiesEmptyUrlCheck(final Map<String, Object> registryProperties, final String urlKey) {
    final Object value = registryProperties.get(urlKey);
    return value == null || StringUtils.isBlank(value.toString());
  }

  public static String checkPropertyOrVariable(final String textToCheck) {
    if (textToCheck == null) {
      return null;
    }
    final String result;
    if (textToCheck.matches("\\$\\{__P\\(.*\\)}")) {
      result = JMeterContextService.getContext().getProperties().getProperty(textToCheck.substring(6, textToCheck.length() - 2));
    } else if (textToCheck.matches("\\$\\{\\w*}")) {
      result = JMeterContextService.getContext().getVariables().get(textToCheck.substring(2, textToCheck.length() - 1));
    } else {
      result = textToCheck;
    }
    return result;
  }
}
