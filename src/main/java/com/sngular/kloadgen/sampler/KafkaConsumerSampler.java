/*
 *  This Source Code Form is subject to the terms of the Mozilla Public
 *  * License, v. 2.0. If a copy of the MPL was not distributed with this
 *  * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.sngular.kloadgen.sampler;

import java.io.Serializable;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Properties;

import com.sngular.kloadgen.util.ProducerKeysHelper;
import com.sngular.kloadgen.util.PropsKeysHelper;
import lombok.AllArgsConstructor;
import lombok.NoArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.jmeter.config.Arguments;
import org.apache.jmeter.protocol.java.sampler.AbstractJavaSamplerClient;
import org.apache.jmeter.protocol.java.sampler.JavaSamplerContext;
import org.apache.jmeter.samplers.SampleResult;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.errors.WakeupException;

@Slf4j
@NoArgsConstructor
@AllArgsConstructor
public class KafkaConsumerSampler extends AbstractJavaSamplerClient implements Serializable {

  private Long timeout;

  private transient KafkaConsumer<Object, Object> consumer;

  @Override
  public final void setupTest(final JavaSamplerContext context) {
    final var props = properties(context);
    final var topic = context.getParameter(ProducerKeysHelper.KAFKA_TOPIC_CONFIG);
    consumer = new KafkaConsumer<>(props);
    consumer.subscribe(Collections.singletonList(topic));
  }

  public final Properties properties(final JavaSamplerContext context) {
    final var props = SamplerUtil.setupCommonConsumerProperties(context);
    props.put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, "false");
    final String timeoutValue = props.getProperty(PropsKeysHelper.TIMEOUT_MILLIS, "5000");
    timeout = Long.parseLong(timeoutValue.trim());
    if (timeout <= 0) {
      timeout = 5000L;
    }
    log.debug("Populated properties: {}", props);
    return props;
  }

  @Override
  public final void teardownTest(final JavaSamplerContext context) {
    if (Objects.nonNull(consumer)) {
      consumer.close(Duration.ofSeconds(5));
    }
  }

  @Override
  public final Arguments getDefaultParameters() {
    return SamplerUtil.getCommonConsumerDefaultParameters();
  }

  @Override
  public final SampleResult runTest(final JavaSamplerContext javaSamplerContext) {
    final var sampleResult = new SampleResult();
    sampleResult.sampleStart();
    if (Objects.isNull(consumer)) {
      fillSampleResult(sampleResult, "Consumer not initialized", false);
      return sampleResult;
    }

    final long effectiveTimeout = timeout == null ? 5000L : timeout;
    final Instant deadline = Instant.now().plusMillis(effectiveTimeout);
    try {
      while (Instant.now().isBefore(deadline)) {
        final long remainingMillis = Math.max(1L, Duration.between(Instant.now(), deadline).toMillis());
        final ConsumerRecords<Object, Object> records = consumer.poll(Duration.ofMillis(remainingMillis));
        if (!records.isEmpty()) {
          final String response = formatRecords(records);
          consumer.commitSync();
          fillSampleResult(sampleResult, response, true);
          return sampleResult;
        }
      }
      fillSampleResult(sampleResult, "No message received within " + effectiveTimeout + " ms", false);
    } catch (final WakeupException ex) {
      log.debug("Consumer wakeup", ex);
      fillSampleResult(sampleResult, "Consumer stopped", false);
    } catch (final RuntimeException ex) {
      log.error("Failed to receive message", ex);
      fillSampleResult(sampleResult, ex.getMessage() != null ? ex.getMessage() : ex.toString(), false);
    }
    return sampleResult;
  }

  private String formatRecords(final ConsumerRecords<Object, Object> records) {
    final StringBuilder builder = new StringBuilder();
    for (final ConsumerRecord<Object, Object> consumerRecord : records) {
      if (builder.length() > 0) {
        builder.append('\n');
      }
      builder.append(prettify(consumerRecord));
    }
    return builder.toString();
  }

  private void fillSampleResult(final SampleResult sampleResult, final String responseData, final boolean successful) {
    if (Objects.nonNull(sampleResult)) {
      sampleResult.setResponseData(responseData, StandardCharsets.UTF_8.name());
      sampleResult.setSuccessful(successful);
      sampleResult.sampleEnd();
    }
  }

  private String prettify(final ConsumerRecord<Object, Object> consumerRecord) {
    return "{ partition: " + consumerRecord.partition() + ", offset: " + consumerRecord.offset() + ", message: { key: " + consumerRecord.key()
           + ", value: " + consumerRecord.value() + " }}";
  }
}
