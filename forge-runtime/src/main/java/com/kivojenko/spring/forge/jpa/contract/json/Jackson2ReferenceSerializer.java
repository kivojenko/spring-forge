package com.kivojenko.spring.forge.jpa.contract.json;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.JsonSerializer;
import com.fasterxml.jackson.databind.SerializerProvider;

import java.io.IOException;

/** {@link ReferenceSerializer} for an application that writes its JSON with Jackson 2. */
public final class Jackson2ReferenceSerializer extends JsonSerializer<Object> {

  @Override
  public void serialize(Object value, JsonGenerator generator, SerializerProvider provider) throws IOException {
    if (value instanceof Iterable<?> entities) {
      generator.writeStartArray();
      for (var entity : entities) {
        write(entity, generator, provider);
      }
      generator.writeEndArray();
    } else {
      write(value, generator, provider);
    }
  }

  private static void write(Object entity, JsonGenerator generator, SerializerProvider provider) throws IOException {
    var reference = EntityReference.of(entity);
    generator.writeStartObject();
    provider.defaultSerializeField(reference.name(), reference.id(), generator);
    generator.writeEndObject();
  }
}
