/*
 *  This Source Code Form is subject to the terms of the Mozilla Public
 *  * License, v. 2.0. If a copy of the MPL was not distributed with this
 *  * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.sngular.kloadgen.sampler;

import java.io.Serial;
import java.io.Serializable;
import java.lang.reflect.InvocationTargetException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import com.sngular.kloadgen.common.SchemaRegistryEnum;
import com.sngular.kloadgen.exception.KLoadGenException;
import com.sngular.kloadgen.loadgen.BaseLoadGenerator;
import com.sngular.kloadgen.model.HeaderMapping;
import com.sngular.kloadgen.randomtool.generator.StatelessGeneratorTool;
import com.sngular.kloadgen.schemaregistry.SchemaRegistryFactory;
import com.sngular.kloadgen.serializer.EnrichedRecord;
import com.sngular.kloadgen.util.JMeterHelper;
import com.sngular.kloadgen.util.ProducerKeysHelper;
import com.sngular.kloadgen.util.PropsKeysHelper;
import com.sngular.kloadgen.util.SchemaRegistryKeyHelper;
import io.apicurio.registry.resolver.SchemaResolverConfig;
import io.apicurio.registry.serde.Legacy4ByteIdHandler;
import io.apicurio.registry.serde.SerdeConfig;
import io.confluent.kafka.schemaregistry.client.SchemaRegistryClient;
import org.apache.commons.lang3.StringUtils;
import org.apache.jmeter.config.Arguments;
import org.apache.jmeter.protocol.java.sampler.AbstractJavaSamplerClient;
import org.apache.jmeter.protocol.java.sampler.JavaSamplerContext;
import org.apache.jmeter.samplers.SampleResult;
import org.apache.jmeter.threads.JMeterContext;
import org.apache.jmeter.threads.JMeterContextService;
import org.apache.jmeter.threads.JMeterVariables;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.clients.producer.RecordMetadata;
import org.apache.kafka.common.KafkaException;
import org.apache.kafka.common.serialization.Serializer;
import org.jetbrains.annotations.NotNull;

public final class KafkaProducerSampler extends AbstractJavaSamplerClient implements Serializable {

  private static final String TEMPLATE = "Topic: %s, partition: %s, offset: %s";

  private static final long SEND_TIMEOUT_SECONDS = 30L;

  @Serial
  private static final long serialVersionUID = 1L;

  private final transient StatelessGeneratorTool statelessGeneratorTool = new StatelessGeneratorTool();

  private transient KafkaProducer<Object, Object> producer;

  private String topic;

  private String msgKeyType;

  private List<String> msgKeyValue;

  private boolean keyMessageFlag = false;

  private transient BaseLoadGenerator generator;

  private transient BaseLoadGenerator keyGenerator;

  private transient Properties props;

  @Override
  public void setupTest(final JavaSamplerContext context) {
    props = new Properties();
    SamplerUtil.populateKafkaClientProperties(context, props, true);
    final var vars = JMeterContextService.getContext().getVariables();

    generator = SamplerUtil.configureValueGenerator(props);

    keyMessageFlag = false;
    keyGenerator = null;
    msgKeyType = null;
    msgKeyValue = null;
    if ("true".equals(vars.get(PropsKeysHelper.SCHEMA_KEYED_MESSAGE_KEY))
        || "true".equals(vars.get(PropsKeysHelper.SIMPLE_KEYED_MESSAGE_KEY))) {
      keyMessageFlag = true;
      if (StringUtils.isNotBlank(vars.get(PropsKeysHelper.KEY_SUBJECT_NAME))
          && !"true".equals(vars.get(PropsKeysHelper.SIMPLE_KEYED_MESSAGE_KEY))) {
        keyGenerator = SamplerUtil.configureKeyGenerator(props);
      } else {
        final String keySerializerConfig = SamplerUtil.firstNonBlank(vars.get(PropsKeysHelper.KEY_SERIALIZER_CLASS_PROPERTY), props.getProperty(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG));
        msgKeyType = SamplerUtil.inferKeyTypeFromSerializer(keySerializerConfig, getMsgKeyType(props, vars));
        msgKeyValue = getMsgKeyValue(props, vars);
      }
    } else {
      props.putIfAbsent(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, ProducerKeysHelper.KEY_SERIALIZER_CLASS_CONFIG_DEFAULT);
    }

    if (ProducerKeysHelper.FLAG_YES.equalsIgnoreCase(context.getParameter(ProducerKeysHelper.APICURIO_LEGACY_ID_HANDLER))) {
      props.put(SerdeConfig.ID_HANDLER, Legacy4ByteIdHandler.class.getName());
    }
    if (StringUtils.isNotBlank(context.getParameter(ProducerKeysHelper.APICURIO_ENABLE_HEADERS_ID))) {
      props.put(SerdeConfig.ENABLE_HEADERS, Boolean.toString(ProducerKeysHelper.FLAG_YES.equalsIgnoreCase(context.getParameter(ProducerKeysHelper.APICURIO_ENABLE_HEADERS_ID))));
    }

    topic = context.getParameter(ProducerKeysHelper.KAFKA_TOPIC_CONFIG);
    try {
      props.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, context.getParameter(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG));
      props.put(ProducerConfig.CLIENT_ID_CONFIG, Objects.toString(context.getParameter(ProducerConfig.CLIENT_ID_CONFIG), ""));
      if (keyMessageFlag && !"true".equals(vars.get(PropsKeysHelper.SIMPLE_KEYED_MESSAGE_KEY))) {
        props.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, calculateKeyProperty(props, vars));
      } else if (keyMessageFlag) {
        props.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, calculateKeyProperty(props, vars));
      }
      if (StringUtils.isBlank(props.getProperty(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG))) {
        props.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, ProducerKeysHelper.VALUE_SERIALIZER_CLASS_CONFIG_DEFAULT);
      }

      producer = new KafkaProducer<>(props,
                                     getSerializerInstance(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, props, context, true),
                                     getSerializerInstance(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, props, context, false));
    } catch (final KafkaException | ClassNotFoundException | InvocationTargetException | NoSuchMethodException | InstantiationException
                   | IllegalAccessException ex) {
      getNewLogger().error("Error creating KafkaProducer: {}", ex.getMessage(), ex);
      throw new KLoadGenException("Error creating KafkaProducer: " + ex.getMessage(), ex);
    }
  }

  @NotNull
  private Serializer getSerializerInstance(final String keySerializerClassConfig, final Properties props, final JavaSamplerContext context, final boolean isKey)
      throws InstantiationException, IllegalAccessException, InvocationTargetException, NoSuchMethodException, ClassNotFoundException {
    final String serializerClassName = props.getProperty(keySerializerClassConfig);
    if (StringUtils.isBlank(serializerClassName)) {
      throw new KLoadGenException("Serializer class is not configured for property " + keySerializerClassConfig);
    }
    final String url = props.getProperty(SchemaRegistryKeyHelper.SCHEMA_REGISTRY_URL);
    final Map<String, Object> properties = new HashMap<>(SamplerUtil.setupSchemaRegistryAuthenticationProperties(context.getJMeterContext().getVariables()));
    props.forEach((key, value) -> {
      final String propertyKey = Objects.toString(key, "");
      if (propertyKey.startsWith("apicurio.") || propertyKey.startsWith("schema.registry.") || propertyKey.startsWith("ssl.")
          || propertyKey.startsWith("basic.") || propertyKey.startsWith("bearer.") || propertyKey.startsWith("user.info")
          || propertyKey.equals(ProducerKeysHelper.VALUE_NAME_STRATEGY) || propertyKey.equals(ProducerKeysHelper.KEY_NAME_STRATEGY)
          || propertyKey.equals(SchemaResolverConfig.ARTIFACT_RESOLVER_STRATEGY)) {
        properties.put(propertyKey, value);
      }
    });
    if (StringUtils.isNotBlank(url)) {
      properties.putIfAbsent(SchemaRegistryKeyHelper.SCHEMA_REGISTRY_URL, url);
    }
    if (context.getJMeterVariables() != null && context.getJMeterVariables().get(PropsKeysHelper.KEY_SCHEMA) != null) {
      properties.putIfAbsent(PropsKeysHelper.KEY_SCHEMA, context.getJMeterVariables().get(PropsKeysHelper.KEY_SCHEMA));
    }
    if (context.getJMeterVariables() != null && context.getJMeterVariables().get(PropsKeysHelper.VALUE_SCHEMA) != null) {
      properties.putIfAbsent(PropsKeysHelper.VALUE_SCHEMA, context.getJMeterVariables().get(PropsKeysHelper.VALUE_SCHEMA));
    }
    Serializer serializer;
    if (serializerClassName.contains("apicurio")) {
      properties.putAll(getStrategyInfo(SchemaRegistryEnum.APICURIO, props));
      serializer = (Serializer) createInstance(Class.forName(serializerClassName), SchemaRegistryEnum.APICURIO, url, properties);
    } else if (serializerClassName.contains("confluent")) {
      properties.putAll(getStrategyInfo(SchemaRegistryEnum.CONFLUENT, props));
      serializer = (Serializer) createInstance(Class.forName(serializerClassName), SchemaRegistryEnum.CONFLUENT, url, properties);
    } else {
      serializer = (Serializer) Class.forName(serializerClassName).getConstructor().newInstance();
    }
    if (serializer instanceof Serializer) {
      serializer.configure(props, isKey);
    }
    return serializer;
  }

  private Map<String, ?> getStrategyInfo(final SchemaRegistryEnum schemaRegistryEnum, final Properties props) {
    final Map<String, Object> result = new HashMap<>();
    final String valueStrategy = props.getProperty(ProducerKeysHelper.VALUE_NAME_STRATEGY);
    final String keyStrategy = props.getProperty(ProducerKeysHelper.KEY_NAME_STRATEGY);
    switch (schemaRegistryEnum) {
      case APICURIO -> {
        final String strategy = props.getProperty(SchemaResolverConfig.ARTIFACT_RESOLVER_STRATEGY);
        if (StringUtils.isNotBlank(strategy)) {
          result.put(SchemaResolverConfig.ARTIFACT_RESOLVER_STRATEGY, strategy);
        }
      }
      case CONFLUENT -> {
        if (StringUtils.isNotBlank(valueStrategy)) {
          result.put(ProducerKeysHelper.VALUE_NAME_STRATEGY, valueStrategy);
          result.put("reference.subject.name.strategy", valueStrategy);
        }
        if (StringUtils.isNotBlank(keyStrategy)) {
          result.put(ProducerKeysHelper.KEY_NAME_STRATEGY, keyStrategy);
        }
      }
      default -> {
      }
    }
    return result;
  }

  private Object createInstance(final Class<?> classToGenerate, final SchemaRegistryEnum schemaRegistryEnum, final String url, final Map<String, ?> properties)
      throws NoSuchMethodException, InvocationTargetException, InstantiationException, IllegalAccessException {
    return switch (schemaRegistryEnum) {
      case APICURIO -> classToGenerate.getConstructor(io.apicurio.registry.rest.client.RegistryClient.class)
                             .newInstance(SchemaRegistryFactory.getSchemaRegistryClient(SchemaRegistryEnum.APICURIO, url, properties));
      case CONFLUENT -> classToGenerate.getConstructor(SchemaRegistryClient.class, Map.class)
                              .newInstance(SchemaRegistryFactory.getSchemaRegistryClient(SchemaRegistryEnum.CONFLUENT, url, properties), properties);
    };
  }

  private String calculateKeyProperty(final Properties props, final JMeterVariables vars) {
    String result = vars.get(PropsKeysHelper.KEY_SERIALIZER_CLASS_PROPERTY);
    if (StringUtils.isBlank(result)) {
      result = props.getProperty(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, ProducerKeysHelper.KEY_SERIALIZER_CLASS_CONFIG_DEFAULT);
    }
    return result;
  }

  private String getMsgKeyType(final Properties props, final JMeterVariables vars) {
    String result = vars.get(PropsKeysHelper.KEY_TYPE);
    if (StringUtils.isBlank(result)) {
      result = props.getProperty(PropsKeysHelper.MESSAGE_KEY_KEY_TYPE);
    }
    if (StringUtils.isBlank(result)) {
      result = PropsKeysHelper.MSG_KEY_TYPE;
    }
    return SamplerUtil.normalizeKeyType(result);
  }

  @NotNull
  private List<String> getMsgKeyValue(final Properties props, final JMeterVariables vars) {
    final List<String> result = new ArrayList<>();
    String rawValue = vars.get(PropsKeysHelper.KEY_VALUE);
    if (Objects.isNull(rawValue)) {
      rawValue = props.getProperty(PropsKeysHelper.MESSAGE_KEY_KEY_VALUE);
    }
    if (Objects.nonNull(rawValue)) {
      result.add(JMeterHelper.checkPropertyOrVariable(rawValue));
    } else {
      result.add("");
    }
    return result;
  }

  @Override
  public void teardownTest(final JavaSamplerContext context) {
    if (Objects.nonNull(producer)) {
      producer.close();
    }
  }

  @Override
  public Arguments getDefaultParameters() {
    return SamplerUtil.getCommonDefaultParameters();
  }

  @Override
  public SampleResult runTest(final JavaSamplerContext javaSamplerContext) {
    final var sampleResult = new SampleResult();
    sampleResult.sampleStart();
    final var jMeterContext = JMeterContextService.getContext();
    if (Objects.isNull(generator)) {
      fillSampleResult(sampleResult, "Error initializing Generator", false);
      return sampleResult;
    }
    if (Objects.isNull(producer)) {
      fillSampleResult(sampleResult, "Error initializing KafkaProducer", false);
      return sampleResult;
    }
    final var messageVal = generator.nextMessage();
    final var kafkaHeaders = safeGetKafkaHeaders(jMeterContext);

    if (Objects.nonNull(messageVal)) {
      try {
        final var producerRecord = getProducerRecord(messageVal);
        final var headersSB = new ArrayList<>(SamplerUtil.populateHeaders(kafkaHeaders, producerRecord));

        sampleResult.setRequestHeaders(StringUtils.join(headersSB, ","));
        fillSamplerResult(producerRecord, sampleResult);

        final var future = producer.send(producerRecord, (metadata, e) -> {
          if (e != null) {
            getNewLogger().error("Send failed for record {}", producerRecord, e);
          }
        });
        final RecordMetadata metadata = future.get(SEND_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        fillSampleResult(sampleResult, prettyPrint(metadata), true);
      } catch (final InterruptedException | ExecutionException | TimeoutException | RuntimeException e) {
        if (e instanceof InterruptedException) {
          Thread.currentThread().interrupt();
        }
        getNewLogger().error("Failed to send message", e);
        fillSampleResult(sampleResult, e.getMessage() != null ? e.getMessage() : e.toString(), false);
      }
    } else {
      getNewLogger().error("Failed to Generate message");
      fillSampleResult(sampleResult, "Failed to Generate message", false);
    }
    return sampleResult;
  }

  private List<HeaderMapping> safeGetKafkaHeaders(final JMeterContext jmeterContext) {
    final var headerMappingList = new ArrayList<HeaderMapping>();
    final var headers = jmeterContext.getSamplerContext().get(ProducerKeysHelper.KAFKA_HEADERS);
    if (headers instanceof List<?>) {
      for (final Object header : (List<?>) headers) {
        if (header instanceof HeaderMapping mapping) {
          headerMappingList.add(mapping);
        }
      }
    }
    return headerMappingList;
  }

  private ProducerRecord<Object, Object> getProducerRecord(final EnrichedRecord messageVal) {
    final ProducerRecord<Object, Object> producerRecord;

    final String keySerializer = props.getProperty(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, "");
    final String valueSerializer = props.getProperty(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, "");

    if (keyMessageFlag) {
      if (Objects.isNull(keyGenerator)) {
        final var key = statelessGeneratorTool.generateObject("key", msgKeyType, 0, msgKeyValue);
        producerRecord = new ProducerRecord<>(topic, key, getObject(messageVal, valueSerializer));
      } else {
        final var key = keyGenerator.nextMessage();
        producerRecord = new ProducerRecord<>(topic, getObject(key, keySerializer), getObject(messageVal, valueSerializer));
      }
    } else {
      producerRecord = new ProducerRecord<>(topic, null, getObject(messageVal, valueSerializer));
    }
    return producerRecord;
  }

  private void fillSamplerResult(final ProducerRecord<Object, Object> producerRecord, final SampleResult sampleResult) {
    final String result = "key: "
                          + producerRecord.key()
                          + ", payload: " + stringValue(producerRecord.value());
    sampleResult.setSamplerData(result);
  }

  private String stringValue(final Object value) {
    final String result;
    if (value instanceof EnrichedRecord enrichedRecord) {
      result = Objects.toString(enrichedRecord.getGenericRecord(), "null");
    } else {
      result = Objects.toString(value, "null");
    }
    return result;
  }

  private void fillSampleResult(final SampleResult sampleResult, final String responseData, final boolean successful) {
    sampleResult.setResponseData(responseData, StandardCharsets.UTF_8.name());
    sampleResult.setSuccessful(successful);
    sampleResult.sampleEnd();
  }

  private String prettyPrint(final RecordMetadata recordMetadata) {
    return String.format(TEMPLATE, recordMetadata.topic(), recordMetadata.partition(), recordMetadata.offset());
  }

  private Object getObject(final EnrichedRecord messageVal, final String serializer) {
    return serializer.contains("com.sngular.kloadgen") && !serializer.contains("Generic") ? messageVal : messageVal.getGenericRecord();
  }
}
