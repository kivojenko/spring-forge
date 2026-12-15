package com.kivojenko.spring.forge.jpa.contract;

import jakarta.persistence.EntityManager;
import jakarta.persistence.OneToMany;
import org.hibernate.Hibernate;
import org.springframework.http.HttpStatus;
import org.springframework.util.ReflectionUtils;
import org.springframework.web.server.ResponseStatusException;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Places an entity in the tree made by its {@link ForgeTree} fields: replaces the parent and children it was given,
 * of which only the id is read, with the stored rows, and points the children at it.
 */
final class EntityTree {
  private final Field parent;
  private final Field children;
  private final EntityManager entityManager;
  private final PatchReferenceResolver references;

  private EntityTree(Field parent, Field children, EntityManager entityManager, PatchReferenceResolver references) {
    this.parent = parent;
    this.children = children;
    this.entityManager = entityManager;
    this.references = references;
  }

  /** Returns the tree {@code type} is part of, or {@code null} if it has no {@link ForgeTree} parent. */
  static EntityTree of(Class<?> type, EntityManager entityManager, PatchReferenceResolver references) {
    var fields = new ArrayList<Field>();
    ReflectionUtils.doWithFields(type, fields::add, field -> field.isAnnotationPresent(ForgeTree.class));
    Field parent = null;
    Field children = null;
    for (var field : fields) {
      ReflectionUtils.makeAccessible(field);
      if (field.isAnnotationPresent(OneToMany.class)) {
        children = field;
      } else {
        parent = field;
      }
    }
    if (parent == null && children != null) {
      throw new IllegalStateException(type.getName() + ": @ForgeTree children need a @ForgeTree parent");
    }
    return parent == null ? null : new EntityTree(parent, children, entityManager, references);
  }

  boolean isParent(Field field) {
    return parent.equals(field);
  }

  boolean isChildren(Field field) {
    return field.equals(children);
  }

  /**
   * Resolves what a new or detached entity was given.
   *
   * @param stored the row it will update, or {@code null} for a new entity. Its children are kept when the entity
   *               names none, since an absent property and an empty list look the same by now.
   */
  Placement place(Object entity, Object stored) {
    var given = childrenOf(entity);
    List<Object> before = stored == null ? List.of() : childrenOf(stored);
    var after = given.isEmpty() ? before : resolve(given);
    var newParent = resolveParent(ReflectionUtils.getField(parent, entity));
    return place(stored == null ? entity : stored, entity, newParent, before, after);
  }

  /**
   * Applies the parent and children of a PATCH body to the managed entity.
   *
   * @param parentGiven   whether the body has the parent, {@code rawParent}
   * @param childrenGiven whether the body has the children, {@code rawChildren}
   */
  Placement patch(Object entity, boolean parentGiven, Object rawParent, boolean childrenGiven, Object rawChildren) {
    var newParent = parentGiven ? resolveParent(rawParent) : ReflectionUtils.getField(parent, entity);
    if (!childrenGiven) {
      checkLoops(entity, newParent, List.of());
      ReflectionUtils.setField(parent, entity, newParent);
      return new Placement(List.of(), List.of());
    }
    var before = childrenOf(entity);
    var after = rawChildren == null
        ? List.<Object>of()
        : resolve(rawChildren instanceof Collection<?> collection ? collection : List.of(rawChildren));
    return place(entity, entity, newParent, before, after);
  }

  private Placement place(Object identity, Object entity, Object newParent, List<Object> before, List<Object> after) {
    checkLoops(identity, newParent, after);
    ReflectionUtils.setField(parent, entity, newParent);
    if (children != null) {
      setChildren(entity, after);
    }
    var released = new ArrayList<>(before);
    var kept = new HashSet<>();
    after.forEach(child -> kept.add(id(child)));
    released.removeIf(child -> kept.contains(id(child)));
    return new Placement(released, List.copyOf(after));
  }

  /** Points the children at the saved entity and the ones it lost at nothing. */
  void apply(Placement placement, Object saved) {
    for (var child : placement.released()) {
      ReflectionUtils.setField(parent, Hibernate.unproxy(child), null);
    }
    for (var child : placement.children()) {
      ReflectionUtils.setField(parent, Hibernate.unproxy(child), saved);
    }
  }

  private void checkLoops(Object entity, Object newParent, List<?> newChildren) {
    var below = new HashSet<>();
    newChildren.forEach(child -> below.add(id(child)));
    var own = id(entity);
    if (own != null) {
      below.add(own);
      if (newChildren.stream().anyMatch(child -> own.equals(id(child)))) {
        throw badRequest("An entity cannot be its own child: " + own);
      }
    }

    Set<Object> seen = new HashSet<>();
    for (var above = newParent; above != null && seen.add(id(above)); ) {
      if (below.contains(id(above))) {
        throw badRequest("An entity cannot be placed below itself or its own children: " + id(above));
      }
      above = ReflectionUtils.getField(parent, Hibernate.unproxy(above));
    }
  }

  private Object resolveParent(Object raw) {
    return raw == null ? null : resolve(raw, parent.getName());
  }

  private List<Object> resolve(Collection<?> raw) {
    var byId = new LinkedHashMap<Object, Object>();
    for (var element : raw) {
      var child = resolve(element, children.getName());
      byId.put(id(child), child);
    }
    return new ArrayList<>(byId.values());
  }

  private Object resolve(Object raw, String name) {
    var type = entityManager.getMetamodel().entity(parent.getType());
    var found = references.resolveById(type, raw);
    if (found == null) {
      throw badRequest("'" + name + "' takes existing rows, given by their id");
    }
    return found;
  }

  private List<Object> childrenOf(Object entity) {
    var value = children == null ? null : ReflectionUtils.getField(children, entity);
    return value == null ? List.of() : new ArrayList<>((Collection<?>) value);
  }

  private void setChildren(Object entity, List<?> values) {
    @SuppressWarnings("unchecked")
    var current = (Collection<Object>) ReflectionUtils.getField(children, entity);
    if (current != null && entityManager.contains(entity)) {
      current.clear(); // Hibernate's own collection has to stay
      current.addAll(values);
    } else {
      ReflectionUtils.setField(
          children, entity, Set.class.isAssignableFrom(children.getType()) ? new LinkedHashSet<>(values) : new ArrayList<>(values));
    }
  }

  private Object id(Object entity) {
    return entityManager.getEntityManagerFactory().getPersistenceUnitUtil().getIdentifier(entity);
  }

  private static ResponseStatusException badRequest(String message) {
    return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
  }

  /** The children to take away from and to give to an entity once it is saved. */
  record Placement(List<Object> released, List<Object> children) {}
}
