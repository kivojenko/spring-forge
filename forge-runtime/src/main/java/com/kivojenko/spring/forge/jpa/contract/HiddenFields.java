package com.kivojenko.spring.forge.jpa.contract;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.introspect.BeanPropertyDefinition;
import jakarta.persistence.metamodel.ManagedType;
import jakarta.persistence.metamodel.SingularAttribute;
import org.springframework.util.ReflectionUtils;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.time.temporal.Temporal;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collection;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * The stored fields of an entity that a client sending back what it was given knows nothing of: the API does not return
 * them, or does not accept them. A {@code PUT} leaving them out means nothing by it, so they keep what is stored.
 *
 * @param unsettable those among {@code fields} a body cannot set at all
 */
record HiddenFields(List<Field> fields, Set<Field> unsettable, Constructor<?> constructor) {

  static HiddenFields of(Class<?> type, ManagedType<?> managed, ObjectMapper mapper) {
    var writing = mapper.getSerializationConfig();
    var written = writing.introspect(writing.constructType(type));
    var returned = names(
        written.findProperties().stream().filter(HiddenFields::isWritten).toList(),
        writing.getDefaultPropertyIgnorals(type, written.getClassInfo()).findIgnoredForSerialization()
    );
    var reading = mapper.getDeserializationConfig();
    var read = reading.introspect(reading.constructType(type));
    var accepted = names(
        read.findProperties().stream().filter(property -> property.getMutator() != null).toList(),
        reading.getDefaultPropertyIgnorals(type, read.getClassInfo()).findIgnoredForDeserialization()
    );

    var fields = new ArrayList<Field>();
    var unsettable = new HashSet<Field>();
    for (var attribute : managed.getAttributes()) {
      if (attribute instanceof SingularAttribute<?, ?> singular && singular.isId()) {
        continue;
      }
      var field = ReflectionUtils.findField(type, attribute.getName());
      if (field == null || field.isAnnotationPresent(ForgeTree.class) || field.isAnnotationPresent(CountOf.class)) {
        continue; // trees and counts have rules of their own
      }
      var name = field.getName().toLowerCase(Locale.ROOT);
      if (returned.contains(name) && accepted.contains(name)) {
        continue;
      }
      ReflectionUtils.makeAccessible(field);
      fields.add(field);
      if (!accepted.contains(name)) {
        unsettable.add(field);
      }
    }
    return new HiddenFields(List.copyOf(fields), Set.copyOf(unsettable), constructor(type));
  }

  private static boolean isWritten(BeanPropertyDefinition property) {
    var reference = property.findReferenceType();
    return property.getAccessor() != null && (reference == null || !reference.isBackReference());
  }

  /** In lower case, as getters of fields like {@code eMail} and {@code isOpen} do not give the name back exactly. */
  private static Set<String> names(List<BeanPropertyDefinition> properties, Set<String> ignored) {
    var names = new HashSet<String>();
    for (var property : properties) {
      if (!ignored.contains(property.getName())) {
        names.add(property.getName().toLowerCase(Locale.ROOT));
        names.add(property.getInternalName().toLowerCase(Locale.ROOT));
        names.add("is" + property.getInternalName().toLowerCase(Locale.ROOT));
      }
    }
    return names;
  }

  private static Constructor<?> constructor(Class<?> type) {
    try {
      var constructor = type.getDeclaredConstructor();
      ReflectionUtils.makeAccessible(constructor);
      return constructor;
    } catch (NoSuchMethodException e) {
      return null;
    }
  }

  /** Gives {@code entity}, as read from a body, the stored value of every hidden field nobody has set on it. */
  void keep(Object entity, Object stored) {
    if (entity == stored || fields.isEmpty()) {
      return;
    }
    // What a field holds when nothing sets it; two of them, to tell defaults such as UUID.randomUUID()
    var blank = blank();
    var another = blank();
    for (var field : fields) {
      if (!field.getDeclaringClass().isInstance(stored)) {
        continue;
      }
      var value = ReflectionUtils.getField(field, entity);
      var initial = blank == null ? null : ReflectionUtils.getField(field, blank);
      var varies = unsettable.contains(field) && another != null
          && (isTime(initial) || !isSame(initial, ReflectionUtils.getField(field, another)));
      if (isEmpty(value) || isSame(value, initial) || varies) {
        // A lazy collection is handed over unread, which Hibernate takes as unchanged
        ReflectionUtils.setField(field, entity, ReflectionUtils.getField(field, stored));
      }
    }
  }

  private Object blank() {
    try {
      return constructor == null ? null : constructor.newInstance();
    } catch (ReflectiveOperationException e) {
      return null;
    }
  }

  /** A default time is the current one, which two objects made at once may share. */
  private static boolean isTime(Object value) {
    return value instanceof Temporal || value instanceof Date || value instanceof Calendar;
  }

  private static boolean isEmpty(Object value) {
    return value == null
        || value instanceof Collection<?> collection && collection.isEmpty()
        || value instanceof Map<?, ?> map && map.isEmpty();
  }

  private static boolean isSame(Object one, Object other) {
    return isEmpty(one) ? isEmpty(other) : Objects.deepEquals(one, other);
  }
}
