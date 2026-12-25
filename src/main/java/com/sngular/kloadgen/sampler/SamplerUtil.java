/*
 *  This Source Code Form is subject to the terms of the Mozilla Public
 *  * License, v. 2.0. If a copy of the MPL was not distributed with this
 *  * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.sngular.kloadgen.sampler;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;
import java.util.Set;

import com.sngular.kloadgen.common.SchemaTypeEnum;
import com.sngular.kloadgen.exception.KLoadGenException;
import com.sngular.kloadgen.loadgen.BaseLoadGenerator;
import com.sngular.kloadgen.loadgen.impl.AvroSRLoadGenerator;
import com.sngular.kloadgen.loadgen.impl.JsonSRLoadGenerator;
import com.sngular.kloadgen.loadgen.impl.PlainTextLoadGenerator;
import com.sngular.kloadgen.loadgen.impl.ProtobufLoadGenerator;
import com.sngular.kloadgen.model.FieldValueMapping;
import com.sngular.kloadgen.model.HeaderMapping;
import com.sngular.kloadgen.schemaregistry.SchemaRegistryAdapter;
import com.sngular.kloadgen.schemaregistry.SchemaRegistryManagerFactory;
import com.sngular.kloadgen.serializer.AvroSerializer;
import com.sngular.kloadgen.serializer.GenericAvroRecordSerializer;
import com.sngular.kloadgen.serializer.GenericJsonRecordSerializer;
import com.sngular.kloadgen.serializer.ProtobufSerializer;
import com.sngular.kloadgen.util.JMeterHelper;
import com.sngular.kloadgen.util.ProducerKeysHelper;
import com.sngular.kloadgen.util.PropsKeysHelper;
import com.sngular.kloadgen.util.SchemaRegistryKeyHelper;
import io.apicurio.registry.resolver.SchemaResolverConfig;
import io.confluent.kafka.schemaregistry.client.SchemaRegistryClientConfig;
import org.apache.commons.lang3.StringUtils;
import org.apache.jmeter.config.Arguments;
import org.apache.jmeter.protocol.java.sampler.JavaSamplerContext;
import org.apache.jmeter.threads.JMeterContextService;
import org.apache.jmeter.threads.JMeterVariables;
import org.apache.kafka.clients.CommonClientConfigs;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.config.SaslConfigs;
import org.apache.kafka.common.config.SslConfigs;
import org.apache.kafka.common.security.auth.SecurityProtocol;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class SamplerUtil {

  private static final Logger LOG = LoggerFactory.getLogger(SamplerUtil.class);

  private static final Set<String> JSON_TYPE_SET = Set.of("json-schema", "json");

  private static final Set<String> NON_KAFKA_PARAMETERS = Set.of(
      ProducerKeysHelper.KAFKA_TOPIC_CONFIG,
      ProducerKeysHelper.ZOOKEEPER_SERVERS,
      ProducerKeysHelper.KERBEROS_ENABLED,
      ProducerKeysHelper.JAAS_ENABLED,
      ProducerKeysHelper.SSL_ENABLED,
      ProducerKeysHelper.APICURIO_LEGACY_ID_HANDLER,
      ProducerKeysHelper.APICURIO_ENABLE_HEADERS_ID,
      ProducerKeysHelper.JAVA_SEC_AUTH_LOGIN_CONFIG,
      ProducerKeysHelper.JAVA_SEC_KRB5_CONFIG,
      PropsKeysHelper.TIMEOUT_MILLIS);

  private static final Map<String, String> KEY_TYPE_ALIASES = Map.ofEntries(
      Map.entry("integer", "int"),
      Map.entry("int32", "int"),
      Map.entry("int64", "long"),
      Map.entry("str", "string"),
      Map.entry("bool", "boolean"));

  private SamplerUtil() {
  }

  @SuppressWarnings("checkstyle:ExecutableStatementCount")
  public static Arguments getCommonDefaultParameters() {
    final Arguments defaultParameters = new Arguments();
    defaultParameters.addArgument(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, ProducerKeysHelper.BOOTSTRAP_SERVERS_CONFIG_DEFAULT);
    defaultParameters.addArgument(ProducerKeysHelper.ZOOKEEPER_SERVERS, ProducerKeysHelper.ZOOKEEPER_SERVERS_DEFAULT);
    defaultParameters.addArgument(ProducerKeysHelper.KAFKA_TOPIC_CONFIG, ProducerKeysHelper.KAFKA_TOPIC_CONFIG_DEFAULT);
    defaultParameters.addArgument(ProducerConfig.COMPRESSION_TYPE_CONFIG, ProducerKeysHelper.COMPRESSION_TYPE_CONFIG_DEFAULT);
    defaultParameters.addArgument(ProducerConfig.BATCH_SIZE_CONFIG, ProducerKeysHelper.BATCH_SIZE_CONFIG_DEFAULT);
    defaultParameters.addArgument(ProducerConfig.LINGER_MS_CONFIG, ProducerKeysHelper.LINGER_MS_CONFIG_DEFAULT);
    defaultParameters.addArgument(ProducerConfig.BUFFER_MEMORY_CONFIG, ProducerKeysHelper.BUFFER_MEMORY_CONFIG_DEFAULT);
    defaultParameters.addArgument(ProducerConfig.ACKS_CONFIG, ProducerKeysHelper.ACKS_CONFIG_DEFAULT);
    defaultParameters.addArgument(ProducerConfig.SEND_BUFFER_CONFIG, ProducerKeysHelper.SEND_BUFFER_CONFIG_DEFAULT);
    defaultParameters.addArgument(ProducerConfig.RECEIVE_BUFFER_CONFIG, ProducerKeysHelper.RECEIVE_BUFFER_CONFIG_DEFAULT);
    defaultParameters.addArgument(CommonClientConfigs.SECURITY_PROTOCOL_CONFIG, SecurityProtocol.PLAINTEXT.name);
    defaultParameters.addArgument(ProducerKeysHelper.KERBEROS_ENABLED, ProducerKeysHelper.FLAG_NO);
    defaultParameters.addArgument(ProducerKeysHelper.JAAS_ENABLED, ProducerKeysHelper.FLAG_NO);
    defaultParameters.addArgument(ProducerKeysHelper.JAVA_SEC_AUTH_LOGIN_CONFIG, ProducerKeysHelper.JAVA_SEC_AUTH_LOGIN_CONFIG_DEFAULT);
    defaultParameters.addArgument(ProducerKeysHelper.JAVA_SEC_KRB5_CONFIG, ProducerKeysHelper.JAVA_SEC_KRB5_CONFIG_DEFAULT);
    defaultParameters.addArgument(ProducerKeysHelper.SASL_KERBEROS_SERVICE_NAME, ProducerKeysHelper.SASL_KERBEROS_SERVICE_NAME_DEFAULT);
    defaultParameters.addArgument(ProducerKeysHelper.SASL_MECHANISM, ProducerKeysHelper.SASL_MECHANISM_DEFAULT);
    defaultParameters.addArgument(ProducerKeysHelper.SSL_ENABLED, ProducerKeysHelper.FLAG_NO);
    defaultParameters.addArgument(SslConfigs.SSL_KEY_PASSWORD_CONFIG, "<Key Password>");
    defaultParameters.addArgument(SslConfigs.SSL_KEYSTORE_LOCATION_CONFIG, "<Keystore Location>");
    defaultParameters.addArgument(SslConfigs.SSL_KEYSTORE_PASSWORD_CONFIG, "<Keystore Password>");
    defaultParameters.addArgument(SslConfigs.SSL_TRUSTSTORE_LOCATION_CONFIG, "<Truststore Location>");
    defaultParameters.addArgument(SslConfigs.SSL_TRUSTSTORE_PASSWORD_CONFIG, "<Truststore Password>");
    defaultParameters.addArgument(ProducerConfig.CLIENT_ID_CONFIG, "");
    defaultParameters.addArgument(ProducerConfig.SECURITY_PROVIDERS_CONFIG, "");
    defaultParameters.addArgument(SslConfigs.SSL_ENABLED_PROTOCOLS_CONFIG, SslConfigs.DEFAULT_SSL_ENABLED_PROTOCOLS);
    defaultParameters.addArgument(SslConfigs.SSL_ENDPOINT_IDENTIFICATION_ALGORITHM_CONFIG, "<Ssl identification algorithm>");
    defaultParameters.addArgument(SslConfigs.SSL_KEYMANAGER_ALGORITHM_CONFIG, SslConfigs.DEFAULT_SSL_KEYMANGER_ALGORITHM);
    defaultParameters.addArgument(SslConfigs.SSL_KEYSTORE_TYPE_CONFIG, SslConfigs.DEFAULT_SSL_KEYSTORE_TYPE);
    defaultParameters.addArgument(SslConfigs.SSL_PROVIDER_CONFIG, "");
    defaultParameters.addArgument(SslConfigs.SSL_PROTOCOL_CONFIG, SslConfigs.DEFAULT_SSL_PROTOCOL);
    defaultParameters.addArgument(SchemaRegistryKeyHelper.ENABLE_AUTO_SCHEMA_REGISTRATION_CONFIG, ProducerKeysHelper.ENABLE_AUTO_SCHEMA_REGISTRATION_CONFIG_DEFAULT);
    defaultParameters.addArgument(ProducerKeysHelper.APICURIO_LEGACY_ID_HANDLER, ProducerKeysHelper.FLAG_NO);
    defaultParameters.addArgument(ProducerKeysHelper.APICURIO_ENABLE_HEADERS_ID, ProducerKeysHelper.FLAG_YES);
    return defaultParameters;
  }

  private static String propertyOrDefault(final String property, final String defaultToken, final String valueToSent) {
    return defaultToken.equals(property) ? valueToSent : property;
  }

  @SuppressWarnings("checkstyle:ExecutableStatementCount")
  public static Arguments getCommonConsumerDefaultParameters() {
    final Arguments defaultParameters = new Arguments();
    defaultParameters.addArgument(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, ProducerKeysHelper.BOOTSTRAP_SERVERS_CONFIG_DEFAULT);
    defaultParameters.addArgument(ProducerKeysHelper.ZOOKEEPER_SERVERS, ProducerKeysHelper.ZOOKEEPER_SERVERS_DEFAULT);
    defaultParameters.addArgument(ProducerKeysHelper.KAFKA_TOPIC_CONFIG, ProducerKeysHelper.KAFKA_TOPIC_CONFIG_DEFAULT);
    defaultParameters.addArgument(ConsumerConfig.SEND_BUFFER_CONFIG, ProducerKeysHelper.SEND_BUFFER_CONFIG_DEFAULT);
    defaultParameters.addArgument(ConsumerConfig.RECEIVE_BUFFER_CONFIG, ProducerKeysHelper.RECEIVE_BUFFER_CONFIG_DEFAULT);
    defaultParameters.addArgument(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
    defaultParameters.addArgument(CommonClientConfigs.SECURITY_PROTOCOL_CONFIG, SecurityProtocol.PLAINTEXT.name);
    defaultParameters.addArgument(PropsKeysHelper.MESSAGE_KEY_KEY_TYPE, PropsKeysHelper.MSG_KEY_TYPE);
    defaultParameters.addArgument(ProducerKeysHelper.KERBEROS_ENABLED, ProducerKeysHelper.FLAG_NO);
    defaultParameters.addArgument(ProducerKeysHelper.JAAS_ENABLED, ProducerKeysHelper.FLAG_NO);
    defaultParameters.addArgument(ProducerKeysHelper.JAVA_SEC_AUTH_LOGIN_CONFIG, ProducerKeysHelper.JAVA_SEC_AUTH_LOGIN_CONFIG_DEFAULT);
    defaultParameters.addArgument(ProducerKeysHelper.JAVA_SEC_KRB5_CONFIG, ProducerKeysHelper.JAVA_SEC_KRB5_CONFIG_DEFAULT);
    defaultParameters.addArgument(ProducerKeysHelper.SASL_KERBEROS_SERVICE_NAME, ProducerKeysHelper.SASL_KERBEROS_SERVICE_NAME_DEFAULT);
    defaultParameters.addArgument(ProducerKeysHelper.SASL_MECHANISM, ProducerKeysHelper.SASL_MECHANISM_DEFAULT);
    defaultParameters.addArgument(ProducerKeysHelper.SSL_ENABLED, ProducerKeysHelper.FLAG_NO);
    defaultParameters.addArgument(SslConfigs.SSL_KEY_PASSWORD_CONFIG, "<Key Password>");
    defaultParameters.addArgument(SslConfigs.SSL_KEYSTORE_LOCATION_CONFIG, "<Keystore Location>");
    defaultParameters.addArgument(SslConfigs.SSL_KEYSTORE_PASSWORD_CONFIG, "<Keystore Password>");
    defaultParameters.addArgument(SslConfigs.SSL_TRUSTSTORE_LOCATION_CONFIG, "<Truststore Location>");
    defaultParameters.addArgument(SslConfigs.SSL_TRUSTSTORE_PASSWORD_CONFIG, "<Truststore Password>");
    defaultParameters.addArgument(ConsumerConfig.CLIENT_ID_CONFIG, "");
    defaultParameters.addArgument(ConsumerConfig.SECURITY_PROVIDERS_CONFIG, "");
    defaultParameters.addArgument(SslConfigs.SSL_ENABLED_PROTOCOLS_CONFIG, SslConfigs.DEFAULT_SSL_ENABLED_PROTOCOLS);
    defaultParameters.addArgument(SslConfigs.SSL_ENDPOINT_IDENTIFICATION_ALGORITHM_CONFIG, SslConfigs.DEFAULT_SSL_ENDPOINT_IDENTIFICATION_ALGORITHM);
    defaultParameters.addArgument(SslConfigs.SSL_KEYMANAGER_ALGORITHM_CONFIG, SslConfigs.DEFAULT_SSL_KEYMANGER_ALGORITHM);
    defaultParameters.addArgument(SslConfigs.SSL_KEYSTORE_TYPE_CONFIG, SslConfigs.DEFAULT_SSL_KEYSTORE_TYPE);
    defaultParameters.addArgument(SslConfigs.SSL_PROVIDER_CONFIG, "");
    defaultParameters.addArgument(SslConfigs.SSL_PROTOCOL_CONFIG, SslConfigs.DEFAULT_SSL_PROTOCOL);
    defaultParameters.addArgument(PropsKeysHelper.TIMEOUT_MILLIS, "5000");
    defaultParameters.addArgument(ConsumerConfig.GROUP_ID_CONFIG, "anonymous");
    defaultParameters.addArgument(ConsumerConfig.FETCH_MIN_BYTES_CONFIG, "1");
    defaultParameters.addArgument(ConsumerConfig.FETCH_MAX_BYTES_CONFIG, "57671680");
    defaultParameters.addArgument(ConsumerConfig.FETCH_MAX_WAIT_MS_CONFIG, "500");
    defaultParameters.addArgument(ConsumerConfig.MAX_POLL_RECORDS_CONFIG, "500");
    defaultParameters.addArgument(ConsumerConfig.MAX_POLL_INTERVAL_MS_CONFIG, "300000");
    defaultParameters.addArgument(ConsumerConfig.SESSION_TIMEOUT_MS_CONFIG, "45000");
    defaultParameters.addArgument(ConsumerConfig.HEARTBEAT_INTERVAL_MS_CONFIG, "3000");
    defaultParameters.addArgument(ConsumerConfig.RECONNECT_BACKOFF_MS_CONFIG, "50");
    defaultParameters.addArgument(ConsumerConfig.RECONNECT_BACKOFF_MAX_MS_CONFIG, "1000");
    return defaultParameters;
  }

  public static void populateKafkaClientProperties(final JavaSamplerContext context, final Properties props, final boolean producer) {
    final Iterator<String> parameters = context.getParameterNamesIterator();
    while (parameters.hasNext()) {
      final String parameterName = parameters.next();
      if (parameterName == null || NON_KAFKA_PARAMETERS.contains(parameterName)) {
        continue;
      }
      final String propertyName = parameterName.startsWith("_") ? parameterName.substring(1) : parameterName;
      final String value = context.getParameter(parameterName);
      if (value == null || isPlaceholder(value)) {
        continue;
      }
      if (propertyName.startsWith("ssl.") && !isSslEnabled(context)) {
        continue;
      }
      if (propertyName.startsWith("sasl.") && !isSecurityEnabled(context)) {
        continue;
      }
      if (SslConfigs.SSL_ENDPOINT_IDENTIFICATION_ALGORITHM_CONFIG.equals(parameterName)
          && "<Ssl identification algorithm>".equals(value)) {
        props.put(propertyName, SslConfigs.DEFAULT_SSL_ENDPOINT_IDENTIFICATION_ALGORITHM);
      } else if (!propertyName.isBlank()) {
        props.put(propertyName, value);
      }
    }
    if (isSslEnabled(context)) {
      copyIfPresent(context, props, SslConfigs.SSL_KEY_PASSWORD_CONFIG);
      copyIfPresent(context, props, SslConfigs.SSL_KEYSTORE_LOCATION_CONFIG);
      copyIfPresent(context, props, SslConfigs.SSL_KEYSTORE_PASSWORD_CONFIG);
      copyIfPresent(context, props, SslConfigs.SSL_TRUSTSTORE_LOCATION_CONFIG);
      copyIfPresent(context, props, SslConfigs.SSL_TRUSTSTORE_PASSWORD_CONFIG);
    }
    props.put(ProducerConfig.CLIENT_ID_CONFIG, Objects.toString(context.getParameter(ProducerConfig.CLIENT_ID_CONFIG), ""));
    if (producer) {
      props.putIfAbsent(ProducerConfig.ACKS_CONFIG, ProducerKeysHelper.ACKS_CONFIG_DEFAULT);
    }
    verifySecurity(context, props);
  }

  private static void copyIfPresent(final JavaSamplerContext context, final Properties props, final String key) {
    final String value = context.getParameter(key);
    if (value != null && !value.isBlank() && !isPlaceholder(value)) {
      props.put(key, value);
    }
  }

  private static boolean isPlaceholder(final String value) {
    final String trimmed = value.trim();
    return trimmed.startsWith("<") && trimmed.endsWith(">");
  }

  private static boolean isSslEnabled(final JavaSamplerContext context) {
    return ProducerKeysHelper.FLAG_YES.equalsIgnoreCase(context.getParameter(ProducerKeysHelper.SSL_ENABLED))
        || Objects.toString(context.getParameter(CommonClientConfigs.SECURITY_PROTOCOL_CONFIG), "").toUpperCase().contains("SSL");
  }

  private static boolean isSecurityEnabled(final JavaSamplerContext context) {
    return isSslEnabled(context)
        || ProducerKeysHelper.FLAG_YES.equalsIgnoreCase(context.getParameter(ProducerKeysHelper.KERBEROS_ENABLED))
        || ProducerKeysHelper.FLAG_YES.equalsIgnoreCase(context.getParameter(ProducerKeysHelper.JAAS_ENABLED))
        || Objects.toString(context.getParameter(CommonClientConfigs.SECURITY_PROTOCOL_CONFIG), "").toUpperCase().contains("SASL");
  }

  public static void setupConsumerDeserializerProperties(final Properties props, final JavaSamplerContext context) {
    if (Objects.nonNull(context.getJMeterVariables().get(PropsKeysHelper.KEY_DESERIALIZER_CLASS_PROPERTY))) {
      props.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, context.getJMeterVariables().get(PropsKeysHelper.KEY_DESERIALIZER_CLASS_PROPERTY));
    } else {
      props.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, "org.apache.kafka.common.serialization.StringDeserializer");
    }
    if (Objects.nonNull(context.getJMeterVariables().get(PropsKeysHelper.VALUE_DESERIALIZER_CLASS_PROPERTY))) {
      props.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, context.getJMeterVariables().get(PropsKeysHelper.VALUE_DESERIALIZER_CLASS_PROPERTY));
    } else {
      props.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, "org.apache.kafka.common.serialization.StringDeserializer");
    }
  }

  public static void setupConsumerSchemaRegistryProperties(final Properties props, final JavaSamplerContext context) {
    final Map<String, String> originals = setupSchemaRegistryAuthenticationProperties(context.getJMeterVariables());
    props.putAll(originals);

    if (Objects.nonNull(context.getJMeterVariables().get(ProducerKeysHelper.VALUE_NAME_STRATEGY))) {
      props.put(ProducerKeysHelper.VALUE_NAME_STRATEGY, context.getJMeterVariables().get(ProducerKeysHelper.VALUE_NAME_STRATEGY));
    }
    if (Objects.nonNull(context.getJMeterVariables().get(ProducerKeysHelper.KEY_NAME_STRATEGY))) {
      props.put(ProducerKeysHelper.KEY_NAME_STRATEGY, context.getJMeterVariables().get(ProducerKeysHelper.KEY_NAME_STRATEGY));
    }
  }

  static Map<String, String> setupSchemaRegistryAuthenticationProperties(final JMeterVariables context) {
    final Map<String, String> props = new HashMap<>();
    if (Objects.nonNull(context) && Objects.nonNull(context.get(SchemaRegistryKeyHelper.SCHEMA_REGISTRY_NAME))) {
      final String registryName = context.get(SchemaRegistryKeyHelper.SCHEMA_REGISTRY_NAME);
      if (StringUtils.isNotBlank(registryName)) {
        final SchemaRegistryAdapter schemaRegistryManager = SchemaRegistryManagerFactory.getSchemaRegistry(registryName);
        final String urlKey = schemaRegistryManager.getSchemaRegistryUrlKey();
        final String url = context.get(urlKey);
        final String fallbackUrl = context.get(SchemaRegistryKeyHelper.SCHEMA_REGISTRY_URL);
        if (StringUtils.isNotBlank(url)) {
          props.put(urlKey, url);
        } else if (StringUtils.isNotBlank(fallbackUrl)) {
          props.put(urlKey, fallbackUrl);
        }
        if (StringUtils.isNotBlank(fallbackUrl)) {
          props.put(SchemaRegistryKeyHelper.SCHEMA_REGISTRY_URL, fallbackUrl);
        }
        props.put(SchemaRegistryKeyHelper.SCHEMA_REGISTRY_NAME, registryName);

        if (ProducerKeysHelper.FLAG_YES.equals(context.get(SchemaRegistryKeyHelper.SCHEMA_REGISTRY_AUTH_FLAG))) {
          final String authMethod = context.get(SchemaRegistryKeyHelper.SCHEMA_REGISTRY_AUTH_KEY);
          if (SchemaRegistryKeyHelper.SCHEMA_REGISTRY_AUTH_BASIC_TYPE.equalsIgnoreCase(authMethod)) {
            props.put(SchemaRegistryClientConfig.BASIC_AUTH_CREDENTIALS_SOURCE, "USER_INFO");
            putIfNonBlank(props, SchemaRegistryClientConfig.USER_INFO_CONFIG, context.get(SchemaRegistryClientConfig.USER_INFO_CONFIG));
          } else if (SchemaRegistryKeyHelper.SCHEMA_REGISTRY_AUTH_BEARER_TYPE.equalsIgnoreCase(authMethod)) {
            props.put(SchemaRegistryClientConfig.BEARER_AUTH_CREDENTIALS_SOURCE, "STATIC_TOKEN");
            putIfNonBlank(props, SchemaRegistryClientConfig.BEARER_AUTH_TOKEN_CONFIG, context.get(SchemaRegistryClientConfig.BEARER_AUTH_TOKEN_CONFIG));
          }
        }
        copySslProperties(context, props);
      }
    }
    return props;
  }

  private static void copySslProperties(final JMeterVariables context, final Map<String, String> props) {
    copyIfNonBlank(props, SslConfigs.SSL_KEYSTORE_LOCATION_CONFIG,
                   firstNonBlank(context.get(SchemaRegistryKeyHelper.SSL_KEYSTORE_LOCATION_KEY),
                                 context.get(SchemaRegistryKeyHelper.SCHEMA_REGISTRY_SSL_KEYSTORE_LOCATION_KEY)));
    copyIfNonBlank(props, SslConfigs.SSL_KEYSTORE_PASSWORD_CONFIG,
                   firstNonBlank(context.get(SchemaRegistryKeyHelper.SSL_KEYSTORE_PASSWORD_KEY),
                                 context.get(SchemaRegistryKeyHelper.SCHEMA_REGISTRY_SSL_KEYSTORE_PASSWORD_KEY)));
    copyIfNonBlank(props, SslConfigs.SSL_TRUSTSTORE_LOCATION_CONFIG,
                   firstNonBlank(context.get(SchemaRegistryKeyHelper.SSL_TRUSTSTORE_LOCATION_KEY),
                                 context.get(SchemaRegistryKeyHelper.SCHEMA_REGISTRY_SSL_TRUSTSTORE_LOCATION_KEY)));
    copyIfNonBlank(props, SslConfigs.SSL_TRUSTSTORE_PASSWORD_CONFIG,
                   firstNonBlank(context.get(SchemaRegistryKeyHelper.SSL_TRUSTSTORE_PASSWORD_KEY),
                                 context.get(SchemaRegistryKeyHelper.SCHEMA_REGISTRY_SSL_TRUSTSTORE_PASSWORD_KEY)));
  }

  private static void putIfNonBlank(final Map<String, String> properties, final String key, final String value) {
    if (StringUtils.isNotBlank(value)) {
      properties.put(key, value);
    }
  }

  public static String firstNonBlank(final String first, final String second) {
    return StringUtils.isNotBlank(first) ? first : second;
  }

  public static void copyIfNonBlank(final Map<String, String> properties, final String key, final String value) {
    if (StringUtils.isNotBlank(value) && !isPlaceholder(value)) {
      properties.put(key, value);
    }
  }


  public static Properties setupCommonConsumerProperties(final JavaSamplerContext context) {
    final Properties props = new Properties();
    copyOptionalParameter(context, props, ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG);

    setupConsumerDeserializerProperties(props, context);
    setupConsumerSchemaRegistryProperties(props, context);

    populateKafkaClientProperties(context, props, false);
    copyOptionalParameter(context, props, ProducerKeysHelper.KAFKA_TOPIC_CONFIG);
    props.put(ConsumerConfig.GROUP_ID_CONFIG, Objects.toString(context.getParameter(ConsumerConfig.GROUP_ID_CONFIG), "anonymous"));

    putVariableIfPresent(context, props, PropsKeysHelper.VALUE_SCHEMA);
    putVariableIfPresent(context, props, PropsKeysHelper.KEY_SCHEMA);
    putVariableIfPresent(context, props, SchemaRegistryKeyHelper.SCHEMA_REGISTRY_URL);

    final String timeout = context.getParameter(PropsKeysHelper.TIMEOUT_MILLIS);
    props.put(PropsKeysHelper.TIMEOUT_MILLIS, StringUtils.isBlank(timeout) ? "5000" : timeout);
    props.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, Objects.toString(context.getParameter(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG), "earliest"));
    copyOptionalParameter(context, props, ConsumerConfig.SEND_BUFFER_CONFIG);
    copyOptionalParameter(context, props, ConsumerConfig.RECEIVE_BUFFER_CONFIG);
    copyOptionalParameter(context, props, ConsumerConfig.FETCH_MIN_BYTES_CONFIG);
    copyOptionalParameter(context, props, ConsumerConfig.FETCH_MAX_BYTES_CONFIG);
    copyOptionalParameter(context, props, ConsumerConfig.FETCH_MAX_WAIT_MS_CONFIG);
    copyOptionalParameter(context, props, ConsumerConfig.MAX_POLL_RECORDS_CONFIG);
    copyOptionalParameter(context, props, ConsumerConfig.MAX_POLL_INTERVAL_MS_CONFIG);
    copyOptionalParameter(context, props, ConsumerConfig.SESSION_TIMEOUT_MS_CONFIG);
    copyOptionalParameter(context, props, ConsumerConfig.HEARTBEAT_INTERVAL_MS_CONFIG);
    copyOptionalParameter(context, props, ConsumerConfig.RECONNECT_BACKOFF_MS_CONFIG);
    copyOptionalParameter(context, props, ConsumerConfig.RECONNECT_BACKOFF_MAX_MS_CONFIG);

    return props;
  }

  private static void putVariableIfPresent(final JavaSamplerContext context, final Properties props, final String variable) {
    if (Objects.nonNull(context.getJMeterVariables().get(variable))) {
      props.put(variable, context.getJMeterVariables().get(variable));
    }
  }

  private static void copyOptionalParameter(final JavaSamplerContext context, final Properties props, final String key) {
    final String value = context.getParameter(key);
    if (StringUtils.isNotBlank(value)) {
      props.put(key, value);
    }
  }

  private static void verifySecurity(final JavaSamplerContext context, final Properties props) {
    if (ProducerKeysHelper.FLAG_YES.equalsIgnoreCase(context.getParameter(ProducerKeysHelper.SSL_ENABLED))) {
      copyIfPresent(context, props, SslConfigs.SSL_KEY_PASSWORD_CONFIG);
      copyIfPresent(context, props, SslConfigs.SSL_KEYSTORE_LOCATION_CONFIG);
      copyIfPresent(context, props, SslConfigs.SSL_KEYSTORE_PASSWORD_CONFIG);
      copyIfPresent(context, props, SslConfigs.SSL_TRUSTSTORE_LOCATION_CONFIG);
      copyIfPresent(context, props, SslConfigs.SSL_TRUSTSTORE_PASSWORD_CONFIG);
    }

    if (ProducerKeysHelper.FLAG_YES.equalsIgnoreCase(context.getParameter(ProducerKeysHelper.KERBEROS_ENABLED))) {
      final String loginConfig = context.getParameter(ProducerKeysHelper.JAVA_SEC_AUTH_LOGIN_CONFIG);
      final String krb5Config = context.getParameter(ProducerKeysHelper.JAVA_SEC_KRB5_CONFIG);
      if (StringUtils.isNotBlank(loginConfig) && !isPlaceholder(loginConfig)) {
        System.setProperty(ProducerKeysHelper.JAVA_SEC_AUTH_LOGIN_CONFIG, loginConfig);
      }
      if (StringUtils.isNotBlank(krb5Config) && !isPlaceholder(krb5Config)) {
        System.setProperty(ProducerKeysHelper.JAVA_SEC_KRB5_CONFIG, krb5Config);
      }
      props.put(ProducerKeysHelper.SASL_KERBEROS_SERVICE_NAME, context.getParameter(ProducerKeysHelper.SASL_KERBEROS_SERVICE_NAME));
    }

    if (ProducerKeysHelper.FLAG_YES.equalsIgnoreCase(context.getParameter(ProducerKeysHelper.JAAS_ENABLED))) {
      final String jaasConfig = context.getParameter(ProducerKeysHelper.JAVA_SEC_AUTH_LOGIN_CONFIG);
      if (StringUtils.isNotBlank(jaasConfig) && !isPlaceholder(jaasConfig)) {
        if (looksLikeInlineJaasConfig(jaasConfig)) {
          props.put(SaslConfigs.SASL_JAAS_CONFIG, jaasConfig);
        } else {
          System.setProperty(ProducerKeysHelper.JAVA_SEC_AUTH_LOGIN_CONFIG, jaasConfig);
        }
      }
    }

    final String endpointAlgorithm = context.getParameter(SslConfigs.SSL_ENDPOINT_IDENTIFICATION_ALGORITHM_CONFIG);
    if (StringUtils.isNotBlank(endpointAlgorithm) && !isPlaceholder(endpointAlgorithm)) {
      props.put(SslConfigs.SSL_ENDPOINT_IDENTIFICATION_ALGORITHM_CONFIG, endpointAlgorithm);
    }

    final String providers = context.getParameter(ProducerConfig.SECURITY_PROVIDERS_CONFIG);
    if (StringUtils.isNotBlank(providers)) {
      props.put(ProducerConfig.SECURITY_PROVIDERS_CONFIG, providers);
    }
    final String sslProvider = context.getParameter(SslConfigs.SSL_PROVIDER_CONFIG);
    if (StringUtils.isNotBlank(sslProvider)) {
      props.put(SslConfigs.SSL_PROVIDER_CONFIG, sslProvider);
    }
    final String sslProtocol = context.getParameter(SslConfigs.SSL_PROTOCOL_CONFIG);
    if (StringUtils.isNotBlank(sslProtocol)) {
      props.put(SslConfigs.SSL_PROTOCOL_CONFIG, sslProtocol);
    }
    final String keyManagerAlgorithm = context.getParameter(SslConfigs.SSL_KEYMANAGER_ALGORITHM_CONFIG);
    if (StringUtils.isNotBlank(keyManagerAlgorithm)) {
      props.put(SslConfigs.SSL_KEYMANAGER_ALGORITHM_CONFIG, keyManagerAlgorithm);
    }
    final String keystoreType = context.getParameter(SslConfigs.SSL_KEYSTORE_TYPE_CONFIG);
    if (StringUtils.isNotBlank(keystoreType)) {
      props.put(SslConfigs.SSL_KEYSTORE_TYPE_CONFIG, keystoreType);
    }
    final String enabledProtocols = context.getParameter(SslConfigs.SSL_ENABLED_PROTOCOLS_CONFIG);
    if (StringUtils.isNotBlank(enabledProtocols)) {
      props.put(SslConfigs.SSL_ENABLED_PROTOCOLS_CONFIG, enabledProtocols);
    }
  }

  private static boolean looksLikeInlineJaasConfig(final String value) {
    final String trimmed = value.trim();
    return trimmed.contains("=") || trimmed.contains(";") || trimmed.toLowerCase().contains("login");
  }

  public static BaseLoadGenerator configureValueGenerator(final Properties props) {
    final JMeterVariables jMeterVariables = JMeterContextService.getContext().getVariables();
    final BaseLoadGenerator generator;

    configureNameStrategy(props, jMeterVariables, ProducerKeysHelper.VALUE_NAME_STRATEGY, true);

    final String schemaType = firstNonBlank(jMeterVariables.get(PropsKeysHelper.VALUE_SCHEMA_TYPE), props.getProperty(PropsKeysHelper.VALUE_SCHEMA_TYPE));
    final String schemaDefinition = firstNonBlank(jMeterVariables.get(PropsKeysHelper.VALUE_SCHEMA), props.getProperty(PropsKeysHelper.VALUE_SCHEMA));
    final String resolvedSchemaType = StringUtils.isNotBlank(schemaType) ? schemaType : detectSchemaType(schemaDefinition);
    if (StringUtils.isNotBlank(resolvedSchemaType)) {
      generator = getBaseLoadGenerator(resolvedSchemaType);
    } else {
      throw new KLoadGenException("Unsupported schema type: value schema type is empty. Supported types: AVRO, JSON, PROTOBUF, noSchema");
    }

    if (generator.getClass().equals(PlainTextLoadGenerator.class)) {
      final List<FieldValueMapping> list = new ArrayList<>();
      list.add(FieldValueMapping.builder().fieldName(Objects.toString(jMeterVariables.get(PropsKeysHelper.VALUE_SCHEMA_PROPERTIES), "value")).build());
      props.put(PropsKeysHelper.VALUE_SCHEMA_PROPERTIES, list);
    }

    final String serializer = firstNonBlank(jMeterVariables.get(PropsKeysHelper.VALUE_SERIALIZER_CLASS_PROPERTY),
                                            firstNonBlank(props.getProperty(PropsKeysHelper.VALUE_SERIALIZER_CLASS_PROPERTY), defaultSerializerFor(resolvedSchemaType, false)));
    props.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, serializer);

    if (StringUtils.isNotBlank(jMeterVariables.get(SchemaRegistryKeyHelper.SCHEMA_REGISTRY_NAME))) {
      final Map<String, String> originals = setupSchemaRegistryAuthenticationProperties(jMeterVariables);
      props.putAll(originals);
      prepareStrategyProperties(props, originals, jMeterVariables, ProducerKeysHelper.VALUE_NAME_STRATEGY);
      generator.setUpGenerator(originals, jMeterVariables.get(PropsKeysHelper.VALUE_SUBJECT_NAME), getFieldValueMappings(jMeterVariables, PropsKeysHelper.VALUE_SCHEMA_PROPERTIES));
    } else {
      final String schema = jMeterVariables.get(PropsKeysHelper.VALUE_SCHEMA);
      if (StringUtils.isBlank(schema)) {
        throw new KLoadGenException("No schema definition found for value generator");
      }
      generator.setUpGenerator(schema, getFieldValueMappings(jMeterVariables, PropsKeysHelper.VALUE_SCHEMA_PROPERTIES));
    }

    return generator;
  }

  public static BaseLoadGenerator configureKeyGenerator(final Properties props) {
    final JMeterVariables jMeterVariables = JMeterContextService.getContext().getVariables();
    final BaseLoadGenerator generator;

    configureNameStrategy(props, jMeterVariables, ProducerKeysHelper.KEY_NAME_STRATEGY, false);

    final String schemaType = firstNonBlank(jMeterVariables.get(PropsKeysHelper.KEY_SCHEMA_TYPE), props.getProperty(PropsKeysHelper.KEY_SCHEMA_TYPE));
    final String schemaDefinition = firstNonBlank(jMeterVariables.get(PropsKeysHelper.KEY_SCHEMA), props.getProperty(PropsKeysHelper.KEY_SCHEMA));
    final String resolvedSchemaType = StringUtils.isNotBlank(schemaType) ? schemaType : detectSchemaType(schemaDefinition);
    if (StringUtils.isNotBlank(resolvedSchemaType)) {
      generator = getBaseLoadGenerator(resolvedSchemaType);
    } else {
      throw new KLoadGenException("Unsupported schema type: key schema type is empty. Supported types: AVRO, JSON, PROTOBUF");
    }

    final String serializer = firstNonBlank(jMeterVariables.get(PropsKeysHelper.KEY_SERIALIZER_CLASS_PROPERTY),
                                            firstNonBlank(props.getProperty(PropsKeysHelper.KEY_SERIALIZER_CLASS_PROPERTY), defaultSerializerFor(resolvedSchemaType, true)));
    props.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, serializer);

    if (StringUtils.isNotBlank(jMeterVariables.get(SchemaRegistryKeyHelper.SCHEMA_REGISTRY_NAME))) {
      final Map<String, String> originals = setupSchemaRegistryAuthenticationProperties(jMeterVariables);
      props.putAll(originals);
      prepareStrategyProperties(props, originals, jMeterVariables, ProducerKeysHelper.KEY_NAME_STRATEGY);
      generator.setUpGenerator(originals, jMeterVariables.get(PropsKeysHelper.KEY_SUBJECT_NAME), getFieldValueMappings(jMeterVariables, PropsKeysHelper.KEY_SCHEMA_PROPERTIES));
    } else {
      final String schema = jMeterVariables.get(PropsKeysHelper.KEY_SCHEMA);
      if (StringUtils.isBlank(schema)) {
        throw new KLoadGenException("No schema definition found for key generator");
      }
      generator.setUpGenerator(schema, getFieldValueMappings(jMeterVariables, PropsKeysHelper.KEY_SCHEMA_PROPERTIES));
    }

    return generator;
  }

  private static void configureNameStrategy(
      final Properties props, final JMeterVariables variables, final String strategyProperty, final boolean valueStrategy) {
    final String schemaRegistryName = variables.get(SchemaRegistryKeyHelper.SCHEMA_REGISTRY_NAME);
    final String configuredStrategy = variables.get(strategyProperty);
    if (SchemaRegistryKeyHelper.SCHEMA_REGISTRY_APICURIO.equalsIgnoreCase(schemaRegistryName)) {
      final String strategy = StringUtils.isNotBlank(configuredStrategy) ? configuredStrategy : ProducerKeysHelper.TOPIC_NAME_STRATEGY_APICURIO;
      props.put(SchemaResolverConfig.ARTIFACT_RESOLVER_STRATEGY, strategy);
      props.put(valueStrategy ? ProducerKeysHelper.VALUE_NAME_STRATEGY : ProducerKeysHelper.KEY_NAME_STRATEGY, strategy);
    } else if (SchemaRegistryKeyHelper.SCHEMA_REGISTRY_CONFLUENT.equalsIgnoreCase(schemaRegistryName)) {
      final String strategy = StringUtils.isNotBlank(configuredStrategy) ? configuredStrategy : ProducerKeysHelper.TOPIC_NAME_STRATEGY_CONFLUENT;
      props.put(valueStrategy ? ProducerKeysHelper.VALUE_NAME_STRATEGY : ProducerKeysHelper.KEY_NAME_STRATEGY, strategy);
    } else if (StringUtils.isNotBlank(configuredStrategy)) {
      props.put(strategyProperty, configuredStrategy);
    }
  }

  private static void prepareStrategyProperties(
      final Properties props, final Map<String, String> originals, final JMeterVariables variables, final String strategyProperty) {
    final String configuredStrategy = variables.get(strategyProperty);
    final String valueStrategy = props.getProperty(ProducerKeysHelper.VALUE_NAME_STRATEGY);
    final String keyStrategy = props.getProperty(ProducerKeysHelper.KEY_NAME_STRATEGY);
    if (StringUtils.isNotBlank(valueStrategy) && !originals.containsKey(ProducerKeysHelper.VALUE_NAME_STRATEGY)) {
      originals.put(ProducerKeysHelper.VALUE_NAME_STRATEGY, valueStrategy);
    }
    if (StringUtils.isNotBlank(keyStrategy) && !originals.containsKey(ProducerKeysHelper.KEY_NAME_STRATEGY)) {
      originals.put(ProducerKeysHelper.KEY_NAME_STRATEGY, keyStrategy);
    }
    if (StringUtils.isNotBlank(configuredStrategy)) {
      originals.put(strategyProperty, configuredStrategy);
    }
  }

  @SuppressWarnings("unchecked")
  private static List<FieldValueMapping> getFieldValueMappings(final JMeterVariables variables, final String property) {
    final Object value = variables.getObject(property);
    if (value instanceof List<?>) {
      return (List<FieldValueMapping>) value;
    }
    return Collections.emptyList();
  }

  private static String defaultSerializerFor(final String schemaType, final boolean key) {
    final String normalized = schemaType.toLowerCase();
    if (JSON_TYPE_SET.contains(normalized)) {
      return GenericJsonRecordSerializer.class.getName();
    }
    if ("protobuf".equals(normalized)) {
      return ProtobufSerializer.class.getName();
    }
    if ("noschema".equals(normalized)) {
      return org.apache.kafka.common.serialization.StringSerializer.class.getName();
    }
    return key ? AvroSerializer.class.getName() : GenericAvroRecordSerializer.class.getName();
  }

  private static String detectSchemaType(final String schema) {
    if (StringUtils.isBlank(schema)) {
      return null;
    }
    final String trimmed = schema.trim();
    if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
      if (trimmed.contains("\"$schema\"") || trimmed.contains("\"properties\"") || trimmed.contains("\"definitions\"")
          || trimmed.contains("\"$defs\"") || trimmed.contains("\"additionalProperties\"")) {
        return SchemaTypeEnum.JSON.name();
      }
      if (trimmed.contains("\"type\"") && (trimmed.contains("\"record\"") || trimmed.contains("\"enum\"") || trimmed.contains("\"fields\"")
          || trimmed.contains("\"namespace\""))) {
        return SchemaTypeEnum.AVRO.name();
      }
      return SchemaTypeEnum.JSON.name();
    }
    if (trimmed.contains("syntax") || trimmed.contains("message ") || trimmed.contains("package ")) {
      return SchemaTypeEnum.PROTOBUF.name();
    }
    return null;
  }

  private static BaseLoadGenerator getBaseLoadGenerator(final String schemaType) {
    final String normalized = schemaType.trim().toLowerCase();
    final BaseLoadGenerator generator;
    if (JSON_TYPE_SET.contains(normalized)) {
      generator = new JsonSRLoadGenerator();
    } else if ("avro".equals(normalized)) {
      generator = new AvroSRLoadGenerator();
    } else if ("protobuf".equals(normalized)) {
      generator = new ProtobufLoadGenerator();
    } else if ("noschema".equals(normalized)) {
      generator = new PlainTextLoadGenerator();
    } else {
      throw new KLoadGenException("Unsupported schema type: " + schemaType + ". Supported types: AVRO, JSON, PROTOBUF, noSchema");
    }
    return generator;
  }

  public static List<String> populateHeaders(final List<HeaderMapping> kafkaHeaders, final ProducerRecord<Object, Object> producerRecord) {
    final List<String> headersSB = new ArrayList<>();
    for (final HeaderMapping kafkaHeader : kafkaHeaders) {
      final String resolvedValue = JMeterHelper.checkPropertyOrVariable(kafkaHeader.getHeaderValue());
      final String headerValue = StringUtils.isBlank(resolvedValue) ? ThreadLocalRandomString.generate(10) : resolvedValue;
      headersSB.add(kafkaHeader.getHeaderName() + ":" + headerValue);
      producerRecord.headers().add(kafkaHeader.getHeaderName(), headerValue.getBytes(StandardCharsets.UTF_8));
    }
    return headersSB;
  }

  public static String normalizeKeyType(final String keyType) {
    if (StringUtils.isBlank(keyType)) {
      return PropsKeysHelper.MSG_KEY_TYPE;
    }
    final String normalized = keyType.trim().toLowerCase();
    return KEY_TYPE_ALIASES.getOrDefault(normalized, normalized);
  }

  public static String inferKeyTypeFromSerializer(final String serializerClass, final String configuredType) {
    final String normalized = normalizeKeyType(configuredType);
    if (StringUtils.isNotBlank(configuredType)) {
      final String raw = configuredType.trim().toLowerCase();
      final boolean explicitKnown = !raw.equals("string") && !raw.equals("str");
      if (explicitKnown) {
        return normalized;
      }
    }
    if (serializerClass != null) {
      if (serializerClass.endsWith("IntegerSerializer")) {
        return "int";
      }
      if (serializerClass.endsWith("LongSerializer")) {
        return "long";
      }
      if (serializerClass.endsWith("ShortSerializer")) {
        return "short";
      }
      if (serializerClass.endsWith("DoubleSerializer")) {
        return "double";
      }
      if (serializerClass.endsWith("FloatSerializer")) {
        return "float";
      }
      if (serializerClass.endsWith("BooleanSerializer")) {
        return "boolean";
      }
      if (serializerClass.endsWith("ByteArraySerializer") || serializerClass.endsWith("BytesSerializer")) {
        return "bytes";
      }
    }
    return normalized;
  }

  private static final class ThreadLocalRandomString {
    private ThreadLocalRandomString() {
    }

    static String generate(final int length) {
      return org.apache.commons.lang3.RandomStringUtils.randomAlphabetic(length);
    }
  }
}
