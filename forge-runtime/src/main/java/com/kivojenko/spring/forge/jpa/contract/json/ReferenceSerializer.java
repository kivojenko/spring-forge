package com.kivojenko.spring.forge.jpa.contract.json;

import tools.jackson.core.JsonGenerator;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.ValueSerializer;

/** Writes an entity, or each one of a collection, as {@code {"id": ...}} (Jackson 3). */
public final class ReferenceSerializer extends ValueSerializer<Object> {

  @Override
  public void serialize(Object value, JsonGenerator generator, SerializationContext context) {
    if (value instanceof Iterable<?> entities) {
      generator.writeStartArray();
      for (var entity : entities) {
        write(entity, generator, context);
      }
      generator.writeEndArray();
    } else {
      write(value, generator, context);
    }
  }

  private static void write(Object entity, JsonGenerator generator, SerializationContext context) {
    var reference = EntityReference.of(entity);
    generator.writeStartObject();
    context.defaultSerializeProperty(reference.name(), reference.id(), generator);
    generator.writeEndObject();
  }
}
