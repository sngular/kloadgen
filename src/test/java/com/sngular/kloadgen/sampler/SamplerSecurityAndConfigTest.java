/*
 *  This Source Code Form is subject to the terms of the Mozilla Public
 *  * License, v. 2.0. If a copy of the MPL was not distributed with this
 *  * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.sngular.kloadgen.sampler;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

import com.sngular.kloadgen.common.SchemaRegistryEnum;
import com.sngular.kloadgen.loadgen.impl.JsonSRLoadGenerator;
import com.sngular.kloadgen.model.FieldValueMapping;
import com.sngular.kloadgen.randomtool.generator.StatelessGeneratorTool;
import com.sngular.kloadgen.util.ProducerKeysHelper;
import com.sngular.kloadgen.util.PropsKeysHelper;
import com.sngular.kloadgen.util.SchemaRegistryKeyHelper;
import io.confluent.kafka.schemaregistry.client.SchemaRegistryClientConfig;
import org.apache.jmeter.protocol.java.sampler.JavaSamplerContext;
import org.apache.jmeter.threads.JMeterContextService;
import org.apache.jmeter.threads.JMeterVariables;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

class SamplerSecurityAndConfigTest {

  @BeforeEach
  void setUp() {
    JMeterContextService.getContext().setVariables(new JMeterVariables());
  }

  @AfterEach
  void tearDown() {
    System.clearProperty(ProducerKeysHelper.JAVA_SEC_AUTH_LOGIN_CONFIG);
  }

  @Test
  void producerKafkaPropertiesIncludeSecurityCompressionAndInlineJaas() {
    final Map<String, String> params = new HashMap<>();
    params.put("bootstrap.servers", "broker:9092");
    params.put("compression.type", "gzip");
    params.put("security.protocol", "SASL_SSL");
    params.put("sasl.mechanism", "PLAIN");
    params.put("jaas.enabled", "YES");
    params.put("java.security.auth.login.config",
               "org.apache.kafka.common.security.plain.PlainLoginModule required username=\"u\" password=\"p\";");
    params.put("ssl.enabled", "YES");
    params.put("ssl.truststore.location", "truststore.jks");
    params.put("ssl.truststore.password", "secret");
    params.put("kafka.topic.name", "topic");
    params.put(PropsKeysHelper.TIMEOUT_MILLIS, "1");
    params.put("_custom.client.setting", "value");

    final JavaSamplerContext context = Mockito.mock(JavaSamplerContext.class);
    Mockito.when(context.getParameterNamesIterator()).thenReturn(params.keySet().iterator());
    Mockito.when(context.getParameter(Mockito.anyString())).thenAnswer(invocation -> params.get(invocation.getArgument(0, String.class)));

    final Properties props = new Properties();
    SamplerUtil.populateKafkaClientProperties(context, props, true);

    Assertions.assertThat(props.getProperty("bootstrap.servers")).isEqualTo("broker:9092");
    Assertions.assertThat(props.getProperty("compression.type")).isEqualTo("gzip");
    Assertions.assertThat(props.getProperty("security.protocol")).isEqualTo("SASL_SSL");
    Assertions.assertThat(props.getProperty("sasl.mechanism")).isEqualTo("PLAIN");
    Assertions.assertThat(props.getProperty("sasl.jaas.config")).contains("PlainLoginModule");
    Assertions.assertThat(props.getProperty("ssl.truststore.location")).isEqualTo("truststore.jks");
    Assertions.assertThat(props.getProperty("ssl.truststore.password")).isEqualTo("secret");
    Assertions.assertThat(props).doesNotContainKeys("kafka.topic.name", PropsKeysHelper.TIMEOUT_MILLIS, "java.security.auth.login.config");
    Assertions.assertThat(props.getProperty("custom.client.setting")).isEqualTo("value");
  }

  @Test
  void schemaRegistryAuthenticationPropertiesIncludeNameUrlAuthAndSsl() {
    final JMeterVariables variables = JMeterContextService.getContext().getVariables();
    variables.put(SchemaRegistryKeyHelper.SCHEMA_REGISTRY_NAME, SchemaRegistryEnum.CONFLUENT.name());
    variables.put(SchemaRegistryKeyHelper.SCHEMA_REGISTRY_URL, "https://registry:8443");
    variables.put(SchemaRegistryKeyHelper.SCHEMA_REGISTRY_AUTH_FLAG, "YES");
    variables.put(SchemaRegistryKeyHelper.SCHEMA_REGISTRY_AUTH_KEY, SchemaRegistryKeyHelper.SCHEMA_REGISTRY_AUTH_BASIC_TYPE);
    variables.put(SchemaRegistryClientConfig.USER_INFO_CONFIG, "user:password");
    variables.put(SchemaRegistryKeyHelper.SSL_TRUSTSTORE_LOCATION_KEY, "truststore.jks");
    variables.put(SchemaRegistryKeyHelper.SSL_TRUSTSTORE_PASSWORD_KEY, "changeit");

    final Map<String, String> result = SamplerUtil.setupSchemaRegistryAuthenticationProperties(variables);
    Assertions.assertThat(result)
              .containsEntry(SchemaRegistryKeyHelper.SCHEMA_REGISTRY_NAME, "CONFLUENT")
              .containsEntry(SchemaRegistryKeyHelper.SCHEMA_REGISTRY_URL, "https://registry:8443")
              .containsEntry("schema.registry.url", "https://registry:8443")
              .containsEntry("basic.auth.credentials.source", "USER_INFO")
              .containsEntry(SchemaRegistryClientConfig.USER_INFO_CONFIG, "user:password")
              .containsEntry("ssl.truststore.location", "truststore.jks")
              .containsEntry("ssl.truststore.password", "changeit");

    final JMeterVariables apicurioVariables = new JMeterVariables();
    apicurioVariables.put(SchemaRegistryKeyHelper.SCHEMA_REGISTRY_NAME, SchemaRegistryEnum.APICURIO.name());
    apicurioVariables.put(SchemaRegistryKeyHelper.SCHEMA_REGISTRY_URL, "https://apicurio:8443");
    final Map<String, String> apicurioResult = SamplerUtil.setupSchemaRegistryAuthenticationProperties(apicurioVariables);
    Assertions.assertThat(apicurioResult)
              .containsEntry(SchemaRegistryKeyHelper.SCHEMA_REGISTRY_NAME, "APICURIO")
              .containsEntry("apicurio.registry.url", "https://apicurio:8443");
  }

  @Test
  void simpleKeyTypeIsCoercedFromSerializerAndAliases() {
    Assertions.assertThat(SamplerUtil.inferKeyTypeFromSerializer("org.apache.kafka.common.serialization.IntegerSerializer", "string")).isEqualTo("int");
    Assertions.assertThat(SamplerUtil.inferKeyTypeFromSerializer("org.apache.kafka.common.serialization.StringSerializer", "integer")).isEqualTo("int");
    Assertions.assertThat(SamplerUtil.inferKeyTypeFromSerializer("org.apache.kafka.common.serialization.LongSerializer", "string")).isEqualTo("long");

    final Object key = new StatelessGeneratorTool().generateObject("key", "int", 0, List.of("123"));
    Assertions.assertThat(key).isInstanceOf(Integer.class).isEqualTo(123);
  }

  @Test
  void consumerPropertiesPropagateSchemaRegistryUrlAndDeserializers() {
    final java.util.Map<String, String> params = new HashMap<>();
    params.put("bootstrap.servers", "broker:9092");
    params.put("group.id", "g1");
    params.put("auto.offset.reset", "earliest");
    params.put("timeout.millis", "250");
    params.put("value.deserializer.class.property", "org.apache.kafka.common.serialization.StringDeserializer");
    final JMeterVariables variables = JMeterContextService.getContext().getVariables();
    variables.put(SchemaRegistryKeyHelper.SCHEMA_REGISTRY_NAME, "CONFLUENT");
    variables.put(SchemaRegistryKeyHelper.SCHEMA_REGISTRY_URL, "https://registry:8443");
    variables.put(PropsKeysHelper.VALUE_SCHEMA, "schema");

    final JavaSamplerContext context = Mockito.mock(JavaSamplerContext.class);
    Mockito.when(context.getJMeterVariables()).thenReturn(variables);
    Mockito.when(context.getParameterNamesIterator()).thenReturn(params.keySet().iterator());
    Mockito.when(context.getParameter(Mockito.anyString())).thenAnswer(invocation -> params.get(invocation.getArgument(0, String.class)));

    final Properties properties = SamplerUtil.setupCommonConsumerProperties(context);
    Assertions.assertThat(properties.getProperty("schema.registry.url")).isEqualTo("https://registry:8443");
    Assertions.assertThat(properties.getProperty("schema.registry.name")).isEqualTo("CONFLUENT");
    Assertions.assertThat(properties.getProperty("bootstrap.servers")).isEqualTo("broker:9092");
    Assertions.assertThat(properties.getProperty("fetch.min.bytes")).isNull();
    Assertions.assertThat(properties.getProperty("value.deserializer")).isEqualTo("org.apache.kafka.common.serialization.StringDeserializer");
    Assertions.assertThat(properties.getProperty("timeout.millis")).isEqualTo("250");
  }

  @Test
  void valueSchemaTypeIsInferredWhenMissing() {
    final JMeterVariables variables = JMeterContextService.getContext().getVariables();
    variables.put(PropsKeysHelper.VALUE_SCHEMA_TYPE, "");
    variables.put(PropsKeysHelper.VALUE_SCHEMA,
                  "{\"$schema\":\"http://json-schema.org/draft-07/schema#\",\"type\":\"object\",\"properties\":{\"name\":{\"type\":\"string\"}},\"required\":[\"name\"]}");
    variables.putObject(PropsKeysHelper.VALUE_SCHEMA_PROPERTIES, List.of(
        FieldValueMapping.builder().fieldName("name").fieldType("string").valueLength(0).fieldValueList("Ada").required(true).isAncestorRequired(true).build()));

    final Properties props = new Properties();
    final var generator = SamplerUtil.configureValueGenerator(props);
    Assertions.assertThat(generator).isInstanceOf(JsonSRLoadGenerator.class);
    Assertions.assertThat(generator.nextMessage()).isNotNull();
  }
}
