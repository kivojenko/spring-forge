package com.kivojenko.spring.forge.jpa.contract.persistence;

import jakarta.persistence.CascadeType;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OneToOne;
import jakarta.persistence.metamodel.Attribute;
import jakarta.persistence.metamodel.ManagedType;
import jakarta.persistence.metamodel.Metamodel;
import jakarta.persistence.metamodel.PluralAttribute;
import jakarta.persistence.metamodel.SingularAttribute;
import jakarta.persistence.metamodel.Type;
import org.hibernate.Hibernate;
import org.springframework.beans.BeanUtils;
import org.springframework.util.ReflectionUtils;

import java.lang.reflect.AnnotatedElement;
import java.lang.reflect.Field;
import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * Points the children an entity is saved with back at it.
 *
 * <p>The foreign key of a {@code mappedBy} association is written from the child's reference to its parent, which
 * Jackson and builders leave empty. Starting from the given entity, this follows every association that cascades
 * {@code PERSIST} or {@code MERGE}, i.e. exactly what saving the entity also saves, and sets that reference on the
 * children of each {@code @OneToMany(mappedBy)} and {@code @OneToOne(mappedBy)} it meets. Children held by an
 * embeddable belong to the entity embedding it.
 *
 * <p>Nothing is loaded to do so: a lazy association that was not read cannot have received new children.
 */
final class ParentLinker {
  private final Supplier<Metamodel> metamodel;
  private final Map<ManagedType<?>, List<Link>> links = new ConcurrentHashMap<>();

  ParentLinker(Supplier<Metamodel> metamodel) {
    this.metamodel = metamodel;
  }

  void link(Object entity) {
    link(entity, Collections.newSetFromMap(new IdentityHashMap<>()));
  }

  private void link(Object entity, Set<Object> seen) {
    if (entity == null || !Hibernate.isInitialized(entity)) {
      return;
    }
    var parent = Hibernate.unproxy(entity);
    if (seen.add(parent)) {
      ManagedType<?> type;
      try {
        type = metamodel.get().managedType(parent.getClass());
      } catch (IllegalArgumentException e) {
        return; // not an entity: Hibernate reports it better
      }
      linkChildren(type, parent, parent, seen);
    }
  }

  /** @param holder the object the attributes are read from: {@code parent} itself or an embeddable inside it */
  private void linkChildren(ManagedType<?> type, Object holder, Object parent, Set<Object> seen) {
    for (var link : links.computeIfAbsent(type, ParentLinker::linksOf)) {
      var value = read(link.member(), holder);
      if (link.embedded()) {
        if (value != null) {
          linkChildren(link.target(), value, parent, seen);
        }
        continue;
      }
      for (var child : children(value)) {
        if (child != null && link.mappedBy() != null && Hibernate.isInitialized(child)) {
          setParent(link.target(), Hibernate.unproxy(child), link.mappedBy(), parent);
        }
        link(child, seen);
      }
    }
  }

  private static Collection<?> children(Object value) {
    if (value == null || !Hibernate.isInitialized(value)) {
      return List.of();
    }
    // Copied: the same collection may be reached again while it is being walked
    return switch (value) {
      case Collection<?> collection -> Arrays.asList(collection.toArray());
      case Map<?, ?> map -> Arrays.asList(map.values().toArray());
      default -> List.of(value);
    };
  }

  /** @param path the child's attribute, which may lie inside its embeddables ({@code "details.parent"}) */
  private static void setParent(ManagedType<?> type, Object child, String path, Object parent) {
    var dot = path.indexOf('.');
    var attribute = type.getAttribute(dot < 0 ? path : path.substring(0, dot));
    var current = read(attribute.getJavaMember(), child);
    if (dot >= 0) {
      if (current != null) {
        var embeddable = (ManagedType<?>) ((SingularAttribute<?, ?>) attribute).getType();
        setParent(embeddable, current, path.substring(dot + 1), parent);
      }
    } else if (current != parent) {
      write(attribute.getJavaMember(), child, parent);
    }
  }

  private static Object read(Member member, Object target) {
    if (member instanceof Field field) {
      ReflectionUtils.makeAccessible(field);
      return ReflectionUtils.getField(field, target);
    }
    var getter = (Method) member;
    ReflectionUtils.makeAccessible(getter);
    return ReflectionUtils.invokeMethod(getter, target);
  }

  private static void write(Member member, Object target, Object value) {
    if (member instanceof Field field) {
      ReflectionUtils.makeAccessible(field);
      ReflectionUtils.setField(field, target, value);
      return;
    }
    var property = BeanUtils.findPropertyForMethod((Method) member, target.getClass());
    if (property != null && property.getWriteMethod() != null) {
      ReflectionUtils.makeAccessible(property.getWriteMethod());
      ReflectionUtils.invokeMethod(property.getWriteMethod(), target, value);
    }
  }

  private static List<Link> linksOf(ManagedType<?> type) {
    return type.getAttributes().stream().map(ParentLinker::linkOf).filter(Objects::nonNull).toList();
  }

  /** Returns {@code null} for an attribute that saving its entity does not save any other through. */
  private static Link linkOf(Attribute<?, ?> attribute) {
    var member = attribute.getJavaMember();
    if (!(member instanceof AnnotatedElement annotated)) {
      return null;
    }
    return switch (attribute.getPersistentAttributeType()) {
      case EMBEDDED -> new Link(member, target(attribute), true, null);
      case ONE_TO_MANY -> {
        var oneToMany = annotated.getAnnotation(OneToMany.class);
        yield oneToMany == null ? null : cascading(attribute, oneToMany.cascade(), oneToMany.mappedBy());
      }
      case ONE_TO_ONE -> {
        var oneToOne = annotated.getAnnotation(OneToOne.class);
        yield oneToOne == null ? null : cascading(attribute, oneToOne.cascade(), oneToOne.mappedBy());
      }
      // These have no single parent to set, but what they save may have children of its own
      case MANY_TO_ONE -> {
        var manyToOne = annotated.getAnnotation(ManyToOne.class);
        yield manyToOne == null ? null : cascading(attribute, manyToOne.cascade(), "");
      }
      case MANY_TO_MANY -> {
        var manyToMany = annotated.getAnnotation(ManyToMany.class);
        yield manyToMany == null ? null : cascading(attribute, manyToMany.cascade(), "");
      }
      default -> null;
    };
  }

  private static Link cascading(Attribute<?, ?> attribute, CascadeType[] cascade, String mappedBy) {
    var cascades = Arrays.stream(cascade)
        .anyMatch(type -> type == CascadeType.ALL || type == CascadeType.PERSIST || type == CascadeType.MERGE);
    return cascades
        ? new Link(attribute.getJavaMember(), target(attribute), false, mappedBy.isEmpty() ? null : mappedBy)
        : null;
  }

  private static ManagedType<?> target(Attribute<?, ?> attribute) {
    Type<?> target = attribute instanceof PluralAttribute<?, ?, ?> plural
        ? plural.getElementType()
        : ((SingularAttribute<?, ?>) attribute).getType();
    return (ManagedType<?>) target;
  }

  /** @param mappedBy the child's attribute to set the parent on, or {@code null} if it has none */
  private record Link(Member member, ManagedType<?> target, boolean embedded, String mappedBy) {}
}
