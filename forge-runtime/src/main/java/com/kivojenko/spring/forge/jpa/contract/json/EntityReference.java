package com.kivojenko.spring.forge.jpa.contract.json;

import jakarta.persistence.Id;
import org.hibernate.Hibernate;
import org.hibernate.proxy.HibernateProxy;
import org.springframework.util.ReflectionUtils;

import java.lang.reflect.Field;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** The id of an entity and the name it has there, read without loading a lazy one. */
record EntityReference(String name, Object id) {
  private static final Map<Class<?>, Field> ID_FIELDS = new ConcurrentHashMap<>();

  static EntityReference of(Object entity) {
    var field = ID_FIELDS.computeIfAbsent(Hibernate.getClassLazy(entity), EntityReference::idField);
    var id = entity instanceof HibernateProxy proxy
        ? proxy.getHibernateLazyInitializer().getIdentifier()
        : ReflectionUtils.getField(field, entity);
    return new EntityReference(field.getName(), id);
  }

  private static Field idField(Class<?> type) {
    for (Class<?> declaring = type; declaring != null; declaring = declaring.getSuperclass()) {
      for (var field : declaring.getDeclaredFields()) {
        if (field.isAnnotationPresent(Id.class)) {
          ReflectionUtils.makeAccessible(field);
          return field;
        }
      }
    }
    throw new IllegalStateException(type.getName() + " has no @Id field to write as a reference");
  }
}
