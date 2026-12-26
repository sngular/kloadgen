/*
 *  This Source Code Form is subject to the terms of the Mozilla Public
 *  * License, v. 2.0. If a copy of the MPL was not distributed with this
 *  * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.sngular.kloadgen.sampler;

import java.lang.reflect.Field;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import org.apache.jmeter.samplers.SampleResult;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.TopicPartition;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

class KafkaConsumerSamplerTest {

  private static void inject(final KafkaConsumerSampler sampler, final String fieldName, final Object value) throws Exception {
    final Field field = KafkaConsumerSampler.class.getDeclaredField(fieldName);
    field.setAccessible(true);
    field.set(sampler, value);
  }

  @Test
  void consumesAllPolledRecordsAndCommitsOnce() throws Exception {
    final KafkaConsumerSampler sampler = new KafkaConsumerSampler();
    @SuppressWarnings("unchecked")
    final KafkaConsumer<Object, Object> consumer = Mockito.mock(KafkaConsumer.class);
    final TopicPartition partition = new TopicPartition("topic", 0);
    final List<ConsumerRecord<Object, Object>> records = List.of(
        new ConsumerRecord<>("topic", 0, 10L, "k1", "v1"),
        new ConsumerRecord<>("topic", 0, 11L, "k2", "v2"));
    final ConsumerRecords<Object, Object> consumerRecords = new ConsumerRecords<>(Map.of(partition, records));
    Mockito.when(consumer.poll(Mockito.any(Duration.class))).thenReturn(consumerRecords);
    inject(sampler, "consumer", consumer);
    inject(sampler, "timeout", 1000L);

    final SampleResult result = sampler.runTest(null);

    Assertions.assertThat(result).isNotNull();
    Assertions.assertThat(result.isSuccessful()).isTrue();
    Assertions.assertThat(result.getResponseDataAsString()).contains("k1", "v1", "k2", "v2");
    Mockito.verify(consumer, Mockito.times(1)).commitSync();
  }

  @Test
  void timeoutReturnsFailureSampleInsteadOfNull() throws Exception {
    final KafkaConsumerSampler sampler = new KafkaConsumerSampler();
    @SuppressWarnings("unchecked")
    final KafkaConsumer<Object, Object> consumer = Mockito.mock(KafkaConsumer.class);
    Mockito.when(consumer.poll(Mockito.any(Duration.class))).thenReturn(ConsumerRecords.empty());
    inject(sampler, "consumer", consumer);
    inject(sampler, "timeout", 20L);

    final SampleResult result = sampler.runTest(null);

    Assertions.assertThat(result).isNotNull();
    Assertions.assertThat(result.isSuccessful()).isFalse();
    Assertions.assertThat(result.getResponseDataAsString()).contains("No message received");
    Mockito.verify(consumer, Mockito.never()).commitSync();
  }
}
