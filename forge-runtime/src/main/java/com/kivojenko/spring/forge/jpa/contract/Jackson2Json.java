package com.kivojenko.spring.forge.jpa.contract;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.introspect.BeanPropertyDefinition;
import java.lang.reflect.Type;
import java.util.List;
import org.springframework.beans.factory.BeanFactory;

/** {@link ForgeJson} on Jackson 2; loaded only when Jackson 2 is on the classpath. */
final class Jackson2Json implements ForgeJson {

  private final ObjectMapper mapper;

  Jackson2Json(ObjectMapper mapper) {
    this.mapper = mapper;
  }

  static Jackson2Json of(BeanFactory beans) {
    var mapper = beans == null ? null : beans.getBeanProvider(ObjectMapper.class).getIfUnique();
    return new Jackson2Json(mapper != null ? mapper : new ObjectMapper().findAndRegisterModules());
  }

  @Override
  public Object convert(Object value, Type type) {
    return mapper.convertValue(value, mapper.getTypeFactory().constructType(type));
  }

  @Override
  public List<Property> written(Class<?> type) {
    var config = mapper.getSerializationConfig();
    var description = config.introspect(config.constructType(type));
    var ignored = config.getDefaultPropertyIgnorals(type, description.getClassInfo()).findIgnoredForSerialization();
    return properties(description.findProperties().stream()
        .filter(property -> property.getAccessor() != null && !isBackReference(property))
        .filter(property -> !ignored.contains(property.getName()))
        .toList());
  }

  @Override
  public List<Property> accepted(Class<?> type) {
    var config = mapper.getDeserializationConfig();
    var description = config.introspect(config.constructType(type));
    var ignored = config.getDefaultPropertyIgnorals(type, description.getClassInfo()).findIgnoredForDeserialization();
    return properties(description.findProperties().stream()
        .filter(property -> property.getMutator() != null)
        .filter(property -> !ignored.contains(property.getName()))
        .toList());
  }

  private static boolean isBackReference(BeanPropertyDefinition property) {
    var reference = property.findReferenceType();
    return reference != null && reference.isBackReference();
  }

  private static List<Property> properties(List<BeanPropertyDefinition> properties) {
    return properties.stream().map(property -> new Property(property.getName(), property.getInternalName())).toList();
  }
}
