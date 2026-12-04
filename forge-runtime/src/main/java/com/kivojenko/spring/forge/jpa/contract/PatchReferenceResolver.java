package com.kivojenko.spring.forge.jpa.contract;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import jakarta.persistence.OneToOne;
import jakarta.persistence.metamodel.Attribute;
import jakarta.persistence.metamodel.EntityType;
import jakarta.persistence.metamodel.ManagedType;
import jakarta.persistence.metamodel.PluralAttribute;
import jakarta.persistence.metamodel.SingularAttribute;
import jakarta.persistence.metamodel.Type;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * Turns the values a PATCH body gives for entity associations into managed entities.
 *
 * <p>A {@code @ManyToOne}, an owning-side {@code @OneToOne} or an element of a {@code @ManyToMany} that arrives as an
 * object carrying the target's id (e.g. {@code {"category": {"id": 8}}} or {@code "regions": [{"name": "Europe"}]})
 * is replaced by the row loaded with {@link EntityManager#find}. The id attribute is looked up in the JPA metamodel,
 * so targets keyed by something other than {@code id} work too. An id that matches no row is a
 * {@code 400 Bad Request}.
 *
 * <p>Values without an id (new objects), {@code @OneToMany} children, {@code @ElementCollection}s, embeddables and
 * targets with a composite {@code @IdClass} are not touched: {@link #resolves} returns {@code false} for them and the
 * caller keeps deserialising them with Jackson.
 */
final class PatchReferenceResolver {
  private final EntityManager entityManager;
  private final ObjectMapper objectMapper;

  PatchReferenceResolver(EntityManager entityManager, ObjectMapper objectMapper) {
    this.entityManager = entityManager;
    this.objectMapper = objectMapper;
  }

  /**
   * Returns the target entity type of {@code name} on {@code ownerClass} if it is an association whose values should
   * be resolved by id, otherwise {@code null}.
   */
  EntityType<?> associationTarget(Class<?> ownerClass, String name, Field field) {
    ManagedType<?> owner;
    Attribute<?, ?> attribute;
    try {
      owner = entityManager.getMetamodel().managedType(ownerClass);
      attribute = owner.getAttribute(name);
    } catch (IllegalArgumentException e) {
      return null; // not a managed type or not a persistent attribute (e.g. @Transient)
    }

    Type<?> target = switch (attribute.getPersistentAttributeType()) {
      case MANY_TO_ONE -> ((SingularAttribute<?, ?>) attribute).getType();
      case ONE_TO_ONE -> isOwningOneToOne(field) ? ((SingularAttribute<?, ?>) attribute).getType() : null;
      case MANY_TO_MANY -> ((PluralAttribute<?, ?, ?>) attribute).getElementType();
      default -> null;
    };
    if (target instanceof EntityType<?> entityType && entityType.hasSingleIdAttribute()) {
      return entityType;
    }
    return null;
  }

  /** Resolves a single-valued association; {@code null} stays {@code null}. */
  Object resolveOne(EntityType<?> target, Object raw, Field field) {
    if (raw == null) {
      return null;
    }
    var resolved = resolveById(target, raw);
    return resolved != null ? resolved : objectMapper.convertValue(raw, field.getType());
  }

  /** Resolves every element of a to-many association; {@code null} becomes an empty list. */
  List<Object> resolveMany(EntityType<?> target, Object raw) {
    var result = new ArrayList<>();
    if (raw == null) {
      return result;
    }
    Collection<?> elements = raw instanceof Collection<?> c ? c : List.of(raw);
    for (var element : elements) {
      if (element == null) {
        continue;
      }
      var resolved = resolveById(target, element);
      result.add(resolved != null ? resolved : objectMapper.convertValue(element, target.getJavaType()));
    }
    return result;
  }

  /**
   * Loads the row {@code raw} points at, or returns {@code null} when {@code raw} carries no id (the caller then
   * deserialises it as a new object).
   */
  private Object resolveById(EntityType<?> target, Object raw) {
    var idAttribute = target.getId(target.getIdType().getJavaType());
    Object id;
    if (raw instanceof Map<?, ?> map) {
      id = map.get(idAttribute.getName());
    } else if (target.getJavaType().isInstance(raw)) {
      id = entityManager.getEntityManagerFactory().getPersistenceUnitUtil().getIdentifier(raw);
    } else {
      return null;
    }
    if (id == null) {
      return null;
    }

    Object typedId;
    try {
      typedId = objectMapper.convertValue(id, idAttribute.getJavaType());
    } catch (IllegalArgumentException e) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST, "Invalid " + target.getName() + " " + idAttribute.getName() + ": " + id, e);
    }
    var found = entityManager.find(target.getJavaType(), typedId);
    if (found == null) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST, target.getName() + " with " + idAttribute.getName() + " " + id + " not found");
    }
    return found;
  }

  private static boolean isOwningOneToOne(Field field) {
    var oneToOne = field.getAnnotation(OneToOne.class);
    return oneToOne == null || oneToOne.mappedBy().isEmpty();
  }
}
