package com.kivojenko.spring.forge.jpa.contract;

import java.lang.reflect.Type;
import java.util.List;
import org.springframework.beans.factory.BeanFactory;
import tools.jackson.databind.BeanDescription;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.cfg.MapperConfig;
import tools.jackson.databind.introspect.BeanPropertyDefinition;
import tools.jackson.databind.json.JsonMapper;

/** {@link ForgeJson} on Jackson 3, for applications without Jackson 2. */
final class Jackson3Json implements ForgeJson {

  private final ObjectMapper mapper;

  Jackson3Json(ObjectMapper mapper) {
    this.mapper = mapper;
  }

  static Jackson3Json of(BeanFactory beans) {
    var mapper = beans == null ? null : beans.getBeanProvider(ObjectMapper.class).getIfUnique();
    return new Jackson3Json(mapper != null ? mapper : JsonMapper.builder().findAndAddModules().build());
  }

  @Override
  public Object convert(Object value, Type type) {
    return mapper.convertValue(value, mapper.getTypeFactory().constructType(type));
  }

  @Override
  public List<Property> written(Class<?> type) {
    var config = mapper.serializationConfig();
    var description = describe(config, type, true);
    var ignored = config.getDefaultPropertyIgnorals(type, description.getClassInfo()).findIgnoredForSerialization();
    return properties(description.findProperties().stream()
        .filter(property -> property.getAccessor() != null && !isBackReference(property))
        .filter(property -> !ignored.contains(property.getName()))
        .toList());
  }

  @Override
  public List<Property> accepted(Class<?> type) {
    var config = mapper.deserializationConfig();
    var description = describe(config, type, false);
    var ignored = config.getDefaultPropertyIgnorals(type, description.getClassInfo()).findIgnoredForDeserialization();
    return properties(description.findProperties().stream()
        .filter(property -> property.getMutator() != null)
        .filter(property -> !ignored.contains(property.getName()))
        .toList());
  }

  private static BeanDescription describe(MapperConfig<?> config, Class<?> type, boolean serialization) {
    var introspector = config.classIntrospectorInstance().forOperation(config);
    var javaType = config.constructType(type);
    var annotations = introspector.introspectClassAnnotations(javaType);
    return serialization
        ? introspector.introspectForSerialization(javaType, annotations)
        : introspector.introspectForDeserialization(javaType, annotations);
  }

  private static boolean isBackReference(BeanPropertyDefinition property) {
    var reference = property.findReferenceType();
    return reference != null && reference.isBackReference();
  }

  private static List<Property> properties(List<BeanPropertyDefinition> properties) {
    return properties.stream().map(property -> new Property(property.getName(), property.getInternalName())).toList();
  }
}
