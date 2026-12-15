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

/**
 * The entities that saving one entity also saves: those reached from it through associations cascading
 * {@code PERSIST} or {@code MERGE}, embeddables included.
 *
 * <p>Walking it loads nothing: a lazy association that was not read cannot have received anything new.
 */
final class SavedGraph {
  private final Map<ManagedType<?>, List<Link>> links = new ConcurrentHashMap<>();

  /** Called for each association of each entity in the graph, also for those that do not cascade. */
  interface Visitor {
    /**
     * @param owner  the entity having the association
     * @param holder the object to read and write it on: {@code owner} or an embeddable inside it
     * @param value  the entity or collection it holds, possibly {@code null} or not loaded
     */
    void visit(Link link, Object owner, Object holder, Object value);
  }

  void walk(Metamodel metamodel, Object root, Visitor visitor) {
    walk(metamodel, root, visitor, Collections.newSetFromMap(new IdentityHashMap<>()));
  }

  private void walk(Metamodel metamodel, Object entity, Visitor visitor, Set<Object> seen) {
    if (entity == null || !Hibernate.isInitialized(entity)) {
      return;
    }
    var owner = Hibernate.unproxy(entity);
    if (!seen.add(owner)) {
      return;
    }
    ManagedType<?> type;
    try {
      type = metamodel.managedType(owner.getClass());
    } catch (IllegalArgumentException e) {
      return; // not an entity: Hibernate reports it better
    }
    walk(metamodel, type, owner, owner, visitor, seen);
  }

  private void walk(
      Metamodel metamodel, ManagedType<?> type, Object owner, Object holder, Visitor visitor, Set<Object> seen
  ) {
    for (var link : links.computeIfAbsent(type, SavedGraph::linksOf)) {
      var value = read(link.member(), holder);
      if (link.embedded()) {
        if (value != null) {
          walk(metamodel, link.target(), owner, value, visitor, seen);
        }
        continue;
      }
      visitor.visit(link, owner, holder, value);
      if (link.cascades()) {
        // Read again: the visitor may have replaced it
        for (var element : elements(read(link.member(), holder))) {
          walk(metamodel, element, visitor, seen);
        }
      }
    }
  }

  /** The entities held by an association, none if it is not loaded. */
  static Collection<?> elements(Object value) {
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

  static Object read(Member member, Object target) {
    if (member instanceof Field field) {
      ReflectionUtils.makeAccessible(field);
      return ReflectionUtils.getField(field, target);
    }
    var getter = (Method) member;
    ReflectionUtils.makeAccessible(getter);
    return ReflectionUtils.invokeMethod(getter, target);
  }

  static void write(Member member, Object target, Object value) {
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
    return type.getAttributes().stream().map(SavedGraph::linkOf).filter(Objects::nonNull).toList();
  }

  /** Returns {@code null} for an attribute that holds no other entity. */
  private static Link linkOf(Attribute<?, ?> attribute) {
    var member = attribute.getJavaMember();
    if (!(member instanceof AnnotatedElement annotated)) {
      return null;
    }
    return switch (attribute.getPersistentAttributeType()) {
      case EMBEDDED -> new Link(attribute, member, target(attribute), true, false, null);
      case ONE_TO_MANY -> {
        var oneToMany = annotated.getAnnotation(OneToMany.class);
        yield oneToMany == null ? null : link(attribute, oneToMany.cascade(), oneToMany.mappedBy());
      }
      case ONE_TO_ONE -> {
        var oneToOne = annotated.getAnnotation(OneToOne.class);
        yield oneToOne == null ? null : link(attribute, oneToOne.cascade(), oneToOne.mappedBy());
      }
      // These have no single parent to set, but what they save may have children of its own
      case MANY_TO_ONE -> {
        var manyToOne = annotated.getAnnotation(ManyToOne.class);
        yield manyToOne == null ? null : link(attribute, manyToOne.cascade(), "");
      }
      case MANY_TO_MANY -> {
        var manyToMany = annotated.getAnnotation(ManyToMany.class);
        yield manyToMany == null ? null : link(attribute, manyToMany.cascade(), "");
      }
      default -> null;
    };
  }

  private static Link link(Attribute<?, ?> attribute, CascadeType[] cascade, String mappedBy) {
    var cascades = Arrays.stream(cascade)
        .anyMatch(type -> type == CascadeType.ALL || type == CascadeType.PERSIST || type == CascadeType.MERGE);
    return new Link(
        attribute, attribute.getJavaMember(), target(attribute), false, cascades, mappedBy.isEmpty() ? null : mappedBy);
  }

  private static ManagedType<?> target(Attribute<?, ?> attribute) {
    Type<?> target = attribute instanceof PluralAttribute<?, ?, ?> plural
        ? plural.getElementType()
        : ((SingularAttribute<?, ?>) attribute).getType();
    return (ManagedType<?>) target;
  }

  /** @param mappedBy the attribute of the other side that owns the association, or {@code null} if this one does */
  record Link(
      Attribute<?, ?> attribute, Member member, ManagedType<?> target, boolean embedded, boolean cascades, String mappedBy
  ) {}
}
