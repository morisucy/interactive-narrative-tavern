package com.intavern.generation;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.exc.InvalidFormatException;
import java.io.IOException;

/** Rejects floating-point JSON tokens instead of allowing Jackson to coerce them to integers. */
public final class StrictIntegerDeserializer extends JsonDeserializer<Integer> {

  @Override
  public Integer deserialize(JsonParser parser, DeserializationContext context) throws IOException {
    if (!parser.hasToken(JsonToken.VALUE_NUMBER_INT)) {
      throw InvalidFormatException.from(
        parser, "Expected an integer JSON number", parser.getValueAsString(), Integer.class
      );
    }
    long value = parser.getLongValue();
    if (value < Integer.MIN_VALUE || value > Integer.MAX_VALUE) {
      throw InvalidFormatException.from(parser, "Integer value is out of range", value, Integer.class);
    }
    return (int) value;
  }
}
