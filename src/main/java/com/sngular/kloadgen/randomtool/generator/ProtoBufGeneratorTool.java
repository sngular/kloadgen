/*
 *  This Source Code Form is subject to the terms of the Mozilla Public
 *  * License, v. 2.0. If a copy of the MPL was not distributed with this
 *  * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.sngular.kloadgen.randomtool.generator;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.google.protobuf.ByteString;
import com.google.protobuf.Descriptors;
import com.google.protobuf.Descriptors.FieldDescriptor;
import com.sngular.kloadgen.model.ConstraintTypeEnum;
import com.sngular.kloadgen.randomtool.random.RandomArray;
import com.sngular.kloadgen.randomtool.random.RandomIterator;
import com.sngular.kloadgen.randomtool.random.RandomObject;
import com.sngular.kloadgen.randomtool.random.RandomSequence;
import com.sngular.kloadgen.randomtool.util.ValidTypeConstants;
import com.sngular.kloadgen.randomtool.util.ValueUtils;
import org.apache.commons.lang3.RandomUtils;

public class ProtoBufGeneratorTool {

  private static final RandomObject RANDOM_OBJECT = new RandomObject();

  private static final RandomArray RANDOM_ARRAY = new RandomArray();

  private static final String ENUM_TYPE = "enum";

  private static final String ENUM_ARRAY_TYPE = "enum-array";

  private final Map<String, Object> context = new HashMap<>();

  public final List<Object> generateArray(final String fieldName, final String fieldType, final int arraySize, final Integer valueLength, final List<String> fieldValuesList) {
    final List<String> parameterList = ValueUtils.replaceValuesContext(fieldValuesList);
    final List<Object> value = new ArrayList<>(Math.max(0, arraySize));
    if ("seq".equalsIgnoreCase(fieldType)) {
      for (int i = 0; i < arraySize; i++) {
        value.add(RandomSequence.generateSeq(fieldName, fieldType, parameterList, context));
      }
    } else if ("it".equalsIgnoreCase(fieldType)) {
      for (int i = 0; i < arraySize; i++) {
        value.add(RandomIterator.generateIteratorForFieldValueList(fieldName, fieldType, parameterList, context));
      }
    } else {
      final Object generated = RANDOM_ARRAY.generateArray(fieldType, valueLength, parameterList, arraySize, Collections.emptyMap());
      if (generated instanceof List<?> list) {
        value.addAll(list);
      } else {
        value.add(generated);
      }
    }
    return value;
  }

  public final List<Object> generateArray(
      final FieldDescriptor elementDescriptor, final String fieldName, final String fieldType, final int arraySize,
      final Integer valueLength, final List<String> fieldValuesList) {
    final List<String> parameterList = ValueUtils.replaceValuesContext(fieldValuesList);
    final List<Object> value = new ArrayList<>(Math.max(0, arraySize));
    if ("seq".equalsIgnoreCase(fieldType) || "it".equalsIgnoreCase(fieldType)) {
      final String underlyingType = protoTypeToValueType(elementDescriptor);
      for (int i = 0; i < arraySize; i++) {
        final Object item;
        if ("seq".equalsIgnoreCase(fieldType)) {
          item = RandomSequence.generateSeq(fieldName, underlyingType, parameterList, context);
        } else {
          item = RandomIterator.generateIteratorForFieldValueList(fieldName, underlyingType, parameterList, context);
        }
        value.add(coerce(elementDescriptor, item));
      }
    } else {
      final Object generated = RANDOM_ARRAY.generateArray(fieldType, valueLength, parameterList, arraySize, Collections.emptyMap());
      if (generated instanceof List<?> list) {
        for (final Object item : list) {
          value.add(coerce(elementDescriptor, item));
        }
      } else {
        value.add(coerce(elementDescriptor, generated));
      }
    }
    return value;
  }

  public final Object generateObject(final Descriptors.EnumDescriptor descriptor, final String fieldType, final int arraySize, final List<String> fieldValuesList) {
    return generateEnumObject(descriptor, descriptor.getName(), fieldType, arraySize, fieldValuesList);
  }

  public final Object generateEnumObject(
      final Descriptors.EnumDescriptor descriptor, final String fieldName, final String fieldType,
      final int arraySize, final List<String> fieldValuesList) {
    final List<String> parameterList = ValueUtils.replaceValuesContext(fieldValuesList);
    if (ENUM_TYPE.equalsIgnoreCase(fieldType)) {
      return getEnumOrGenerate(descriptor, fieldName, fieldType, parameterList);
    }
    if (ENUM_ARRAY_TYPE.equalsIgnoreCase(fieldType)) {
      final List<Object> values = new ArrayList<>(Math.max(0, arraySize));
      for (int i = 0; i < arraySize; i++) {
        values.add(getEnumOrGenerate(descriptor, fieldName + "[" + i + "]", ENUM_TYPE, parameterList));
      }
      return values;
    }
    if ("it".equalsIgnoreCase(fieldType) || "seq".equalsIgnoreCase(fieldType)) {
      final List<Object> values = new ArrayList<>(Math.max(0, arraySize == 0 ? 1 : arraySize));
      for (int i = 0; i < (arraySize == 0 ? 1 : arraySize); i++) {
        final Object rawValue;
        if (parameterList.isEmpty()) {
          rawValue = descriptor.getValues().get(RandomUtils.nextInt(0, Math.max(1, descriptor.getValues().size())));
        } else {
          rawValue = RandomIterator.generateIteratorForFieldValueList(fieldName, "string", parameterList, context);
        }
        values.add(toEnumValue(descriptor, rawValue));
      }
      return arraySize == 0 ? values.get(0) : values;
    }
    return descriptor.getValues().get(RandomUtils.nextInt(0, Math.max(1, descriptor.getValues().size())));
  }

  public final Object generateObject(
      final FieldDescriptor descriptor, final String fieldType, final Integer valueLength, final List<String> fieldValuesList,
      final Map<ConstraintTypeEnum, String> constraints) {
    return generateValue(descriptor, descriptor.getName(), fieldType, valueLength, fieldValuesList, constraints);
  }

  public final Object generateValue(
      final FieldDescriptor descriptor, final String fieldName, final String fieldType, final Integer valueLength,
      final List<String> fieldValuesList, final Map<ConstraintTypeEnum, String> constraints) {
    final List<String> parameterList = ValueUtils.replaceValuesContext(fieldValuesList);
    Object value;
    if ("it".equalsIgnoreCase(fieldType) || "seq".equalsIgnoreCase(fieldType)) {
      final String underlyingType = protoTypeToValueType(descriptor);
      if ("it".equalsIgnoreCase(fieldType)) {
        value = parameterList.isEmpty()
            ? null
            : RandomIterator.generateIteratorForFieldValueList(fieldName, underlyingType, parameterList, context);
      } else {
        value = RandomSequence.generateSeq(fieldName, underlyingType, parameterList, context);
      }
    } else if (descriptor.getType() == FieldDescriptor.Type.BYTES) {
      value = RANDOM_OBJECT.generateRandom(ValidTypeConstants.BYTES, valueLength, parameterList, constraints);
    } else if (descriptor.getType() == FieldDescriptor.Type.ENUM) {
      value = toEnumValue(descriptor.getEnumType(),
                          parameterList.isEmpty()
                              ? descriptor.getEnumType().getValues().get(RandomUtils.nextInt(0, Math.max(1, descriptor.getEnumType().getValues().size())))
                              : parameterList.get(RandomUtils.nextInt(0, parameterList.size())));
    } else {
      final String effectiveType = fieldType == null || fieldType.isBlank() || "bytestring".equalsIgnoreCase(fieldType)
          ? protoTypeToValueType(descriptor) : fieldType;
      value = RANDOM_OBJECT.generateRandom(effectiveType, valueLength, parameterList, constraints);
    }
    return descriptor.getType() == FieldDescriptor.Type.ENUM ? toEnumValue(descriptor.getEnumType(), value) : coerce(descriptor, value);
  }

  public final Object generateRawObject(
      final String fieldType, final Integer valueLength, final List<String> fieldValuesList, final Map<ConstraintTypeEnum, String> constraints) {
    return RANDOM_OBJECT.generateRandom(fieldType, valueLength, fieldValuesList, constraints);
  }

  public Object coerce(final FieldDescriptor descriptor, final Object value) {
    if (value == null) {
      return null;
    }
    return switch (descriptor.getType()) {
      case BYTES -> toByteString(value);
      case STRING -> value.toString();
      case INT32, SINT32, SFIXED32, UINT32, FIXED32 -> toNumber(value).intValue();
      case INT64, SINT64, SFIXED64, UINT64, FIXED64 -> toNumber(value).longValue();
      case FLOAT -> toNumber(value).floatValue();
      case DOUBLE -> toNumber(value).doubleValue();
      case BOOL -> value instanceof Boolean bool ? bool : Boolean.parseBoolean(value.toString());
      case ENUM -> toEnumValue(descriptor.getEnumType(), value);
      default -> value;
    };
  }

  private ByteString toByteString(final Object value) {
    if (value instanceof ByteString byteString) {
      return byteString;
    }
    if (value instanceof byte[] bytes) {
      return ByteString.copyFrom(bytes);
    }
    if (value instanceof ByteBuffer buffer) {
      final ByteBuffer duplicate = buffer.slice();
      final byte[] bytes = new byte[duplicate.remaining()];
      duplicate.get(bytes);
      return ByteString.copyFrom(bytes);
    }
    return ByteString.copyFrom(value.toString().getBytes(StandardCharsets.UTF_8));
  }

  private Number toNumber(final Object value) {
    if (value instanceof Number number) {
      return number;
    }
    final String text = value.toString().trim();
    if (text.contains(".")) {
      return Double.parseDouble(text);
    }
    return Long.parseLong(text);
  }

  private Object toEnumValue(final Descriptors.EnumDescriptor descriptor, final Object value) {
    if (value instanceof Descriptors.EnumValueDescriptor enumValue) {
      return enumValue;
    }
    Descriptors.EnumValueDescriptor resolved = null;
    if (value != null) {
      if (value instanceof Number number) {
        resolved = descriptor.findValueByNumber(number.intValue());
      } else {
        resolved = descriptor.findValueByName(value.toString());
      }
    }
    if (resolved == null) {
      resolved = descriptor.getValues().isEmpty() ? null : descriptor.getValues().get(0);
    }
    if (resolved == null) {
      throw new IllegalArgumentException("Enum " + descriptor.getFullName() + " has no values");
    }
    return resolved;
  }

  private Object getEnumOrGenerate(
      final Descriptors.EnumDescriptor descriptor, final String fieldName, final String fieldType, final List<String> parameterList) {
    if (parameterList.isEmpty()) {
      return descriptor.getValues().get(RandomUtils.nextInt(0, Math.max(1, descriptor.getValues().size())));
    }
    if ("it".equalsIgnoreCase(fieldType)) {
      return RandomIterator.generateIteratorForFieldValueList(fieldName, "string", parameterList, context);
    }
    if ("seq".equalsIgnoreCase(fieldType)) {
      return RandomSequence.generateSeq(fieldName, "string", parameterList, context);
    }
    final String symbol = parameterList.get(RandomUtils.nextInt(0, parameterList.size()));
    return toEnumValue(descriptor, symbol);
  }

  private String protoTypeToValueType(final FieldDescriptor descriptor) {
    return switch (descriptor.getType()) {
      case INT32, SINT32, SFIXED32, UINT32, FIXED32 -> ValidTypeConstants.INT;
      case INT64, SINT64, SFIXED64, UINT64, FIXED64 -> ValidTypeConstants.LONG;
      case FLOAT -> ValidTypeConstants.FLOAT;
      case DOUBLE -> ValidTypeConstants.DOUBLE;
      case BOOL -> ValidTypeConstants.BOOLEAN;
      case STRING -> ValidTypeConstants.STRING;
      case BYTES -> ValidTypeConstants.BYTES;
      case ENUM -> ENUM_TYPE;
      default -> ValidTypeConstants.STRING;
    };
  }
}
