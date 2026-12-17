package com.kivojenko.spring.forge.jpa.contract;

import com.fasterxml.jackson.databind.JavaType;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kivojenko.spring.forge.jpa.contract.persistence.SharedValues;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityNotFoundException;
import jakarta.persistence.PersistenceContext;
import org.hibernate.Hibernate;
import org.hibernate.Session;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.transaction.annotation.Transactional;

import org.springframework.util.ReflectionUtils;
import java.lang.reflect.Field;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Abstract base class for generated services.
 * Provides standard business logic for CRUD operations.
 *
 * @param <E>  the entity type
 * @param <ID> the ID type
 * @param <R>  the repository type
 */
public abstract class ForgeService<E, ID, R extends JpaRepository<E, ID>> {
  @Autowired
  protected R repository;

  // Optional: use the application's configured ObjectMapper when present, otherwise a
  // self-constructed default. PATCH map->entity conversion needs no app-specific config.
  @Autowired(required = false)
  protected ObjectMapper objectMapper;

  private ObjectMapper objectMapper() {
    if (objectMapper == null) {
      objectMapper = new ObjectMapper().findAndRegisterModules();
    }
    return objectMapper;
  }

  @PersistenceContext
  protected EntityManager entityManager;

  // Optional: absent without Spring Boot's auto-configuration
  @Autowired(required = false)
  private SharedValues sharedValues;

  private final Map<Class<?>, HiddenFields> hiddenFields = new ConcurrentHashMap<>();

  /** Done on every save anyway; here so that fixParameters and fixPatch already see the stored values. */
  private void resolveSharedValues(E entity) {
    if (sharedValues != null) {
      sharedValues.resolve(entityManager.unwrap(Session.class), entity);
    }
  }

  /**
   * Fixes or transforms the given entity before it is saved.
   * By default, returns the entity as is.
   *
   * @param entity the entity to fix
   * @return the fixed entity
   */
  public E fixParameters(E entity) {
    return entity;
  }

  /**
   * Hook applied to the managed entity after PATCH fields have been merged in.
   *
   * <p>Unlike {@link #fixParameters(Object)} (used by create and PUT-update), this receives the
   * already-managed entity with the partial changes applied in place, so overrides can wire
   * bidirectional back-references or resolve shared values (e.g. de-duplicated translations)
   * without swapping the entity instance. Swapping the instance here would discard the merged
   * collections. Default implementation is a no-op.
   *
   * @param entity the managed entity with PATCH fields already applied
   * @return the entity to persist
   */
  protected E fixPatch(E entity) {
    return entity;
  }

  /**
   * Retrieves an entity by its ID.
   *
   * @param id the ID of the entity to retrieve
   * @return the found entity
   * @throws EntityNotFoundException if no entity with the given ID exists
   */
  public E getById(ID id) {
    return repository.findById(id).orElseThrow(EntityNotFoundException::new);
  }

  /**
   * Retrieves a collection association of an entity together with everything {@code view} will write of it, in a
   * number of queries that does not depend on the number of rows (see {@link AssociationReader}).
   *
   * <p>The owner is loaded first, so an unknown id is an {@link EntityNotFoundException} and an owner with nothing
   * attached is an empty list.
   *
   * @param id        the ID of the owner
   * @param attribute the name of the collection attribute
   * @param view      the Jackson view the result will be written with
   * @return the associated entities, in no particular order
   * @throws EntityNotFoundException if no entity with the given ID exists
   */
  @Transactional(readOnly = true)
  public <T> List<T> readAssociation(ID id, String attribute, Class<?> view) {
    var owner = getById(id);
    return new AssociationReader(entityManager, view).read(getEntityClass(), owner, attribute);
  }

  /**
   * Checks if an entity with the given ID exists.
   *
   * @param id the ID to check
   * @return true if it exists, false otherwise
   */
  public boolean exists(ID id) {
    return repository.existsById(id);
  }

  /**
   * Creates a new entity.
   *
   * @param entity the entity to create
   * @return the saved entity
   */
  @Transactional
  public E create(E entity) {
    resolveSharedValues(entity);
    var tree = tree();
    var placement = tree == null ? null : tree.place(entity, null);
    entity = fixParameters(entity);

    // Ensure DB-generated values (e.g., defaults, triggers) are materialized
    entity = repository.saveAndFlush(entity);
    if (tree != null) {
      tree.apply(placement, entity);
      entityManager.flush();
    }
    entityManager.refresh(entity);
    return entity;
  }

  /**
   * Updates an existing entity.
   *
   * <p>Fields the API does not return or does not accept, such as {@code @JsonIgnore} ones and write-only
   * associations, keep what is stored unless {@code entity} has a value for them. {@link #fixParameters(Object)}
   * already sees it. To clear a write-only one, use {@link #patch(Object, Map)}.
   *
   * @param id     the ID of the entity to update
   * @param entity the entity with updated data
   * @return the saved entity
   * @throws EntityNotFoundException if the entity with the given ID does not exist
   */
  @Transactional
  public E update(ID id, E entity) {
    if (!repository.existsById(id)) {
      throw new EntityNotFoundException();
    }
    setId(entity, id);
    keepCounts(entity, id);
    keepHidden(entity, id);
    resolveSharedValues(entity);
    var tree = tree();
    var placement = tree == null ? null : tree.place(entity, entityManager.find(getEntityClass(), id));
    entity = fixParameters(entity);

    var saved = repository.save(entity);
    if (tree != null) {
      tree.apply(placement, saved);
    }
    return saved;
  }

  /**
   * Applies a partial update to an existing (managed) entity. Fields present in the
   * {@code fields} map are applied to the persisted entity by name; the {@code id} field
   * (if present) is ignored, and fields absent from the map keep their current values.
   *
   * <p>Each incoming value is deserialized into the target field's <em>generic</em> type via
   * Jackson, so scalars, enums, nested objects and typed collections (e.g. {@code Set<ProductImage>})
   * become real instances rather than raw maps. Collection-typed fields are merged in place
   * (clear + add) so that {@code orphanRemoval}/all-delete-orphan mappings keep working and the
   * managed collection wrapper is preserved.
   *
   * <p>Entity associations ({@code @ManyToOne}, owning-side {@code @OneToOne}, elements of {@code @ManyToMany})
   * given as an object carrying the target's id, e.g. {@code {"category": {"id": 8}}}, are replaced by the managed
   * row loaded by that id (the id attribute comes from the JPA metamodel, so it need not be called {@code id}).
   * Other properties sent alongside the id are ignored. An id that matches no row is a {@code 400 Bad Request};
   * {@code null} clears a single association and empties a to-many one. Values without an id are deserialised as
   * before.
   *
   * <p>{@link ForgeTree} fields are applied last, together: a parent or children that would make a loop are a
   * {@code 400 Bad Request}.
   *
   * <p>Entity-specific wiring (bidirectional back-references, shared-value resolution) should be
   * performed by overriding {@link #fixPatch(Object)}.
   *
   * @param id the ID of the entity to patch
   * @param fields map of field names to desired values
   * @return the updated entity
   */
  @Transactional
  public E patch(ID id, Map<String, Object> fields) {
    var entity = repository.findById(id).orElseThrow(EntityNotFoundException::new);

    if (fields == null || fields.isEmpty()) {
      return entity;
    }

    Class<?> clazz = entity.getClass();
    var references = new PatchReferenceResolver(entityManager, objectMapper());
    var writable = writableProperties(clazz);
    var tree = EntityTree.of(clazz, entityManager, references);
    Field treeParent = null;
    Field treeChildren = null;
    for (var entry : fields.entrySet()) {
      String name = entry.getKey();
      if (name == null || name.isBlank() || name.equalsIgnoreCase("id")) {
        continue;
      }
      if (!writable.contains(name)) {
        continue; // @JsonIgnore'd, read-only or not a JSON property at all: PUT/POST could not set it either
      }

      Field field = ReflectionUtils.findField(clazz, name);
      if (field == null) {
        continue; // unknown field - skip
      }
      if (tree != null && tree.isParent(field)) {
        treeParent = field;
        continue;
      }
      if (tree != null && tree.isChildren(field)) {
        treeChildren = field;
        continue;
      }
      field.setAccessible(true);

      Object current = ReflectionUtils.getField(field, entity);

      // Associations given by id ({"category": {"id": 8}}, "tags": [{"id": 1}]) point at existing rows:
      // load those instead of deserialising detached copies that carry nothing but the id.
      // Values with a SharedValueResolver are left to it, as it may create what is not stored yet.
      var shared = sharedValues != null && sharedValues.handles(field.getType());
      var association = shared ? null : references.associationTarget(clazz, name, field);
      if (association != null) {
        if (Collection.class.isAssignableFrom(field.getType())) {
          var resolved = references.resolveMany(association, entry.getValue());
          if (current instanceof Collection<?>) {
            @SuppressWarnings("unchecked")
            Collection<Object> managed = (Collection<Object>) current;
            managed.clear();
            managed.addAll(resolved);
          } else {
            Collection<Object> fresh = java.util.Set.class.isAssignableFrom(field.getType())
                ? new java.util.LinkedHashSet<>(resolved)
                : resolved;
            ReflectionUtils.setField(field, entity, fresh);
          }
        } else {
          ReflectionUtils.setField(field, entity, references.resolveOne(association, entry.getValue(), field));
        }
        continue;
      }

      // Deserialize into the field's generic type so collection elements and nested
      // objects become real entities (Set<ProductImage>), not raw LinkedHashMaps.
      JavaType javaType = objectMapper().getTypeFactory().constructType(field.getGenericType());
      Object value = shared && field.getType().isInstance(entry.getValue())
          ? entry.getValue()
          : objectMapper().convertValue(entry.getValue(), javaType);

      if (current instanceof Collection<?> && value instanceof Collection<?>) {
        // Mutate the managed collection in place (never replace the instance, which would
        // break all-delete-orphan mappings and detach Hibernate's collection wrapper).
        //
        // This replaces children via orphan-removal delete + re-insert within one flush, where
        // Hibernate orders INSERTs before DELETEs. If the entity has a unique constraint on
        // (child, parent) and the replacement reuses an existing key, perform it as TWO PATCH
        // calls: first set the collection to [] (delete-only), then PATCH the new elements
        // (insert-only). That avoids the transient collision without an intra-call flush.
        @SuppressWarnings("unchecked")
        Collection<Object> target = (Collection<Object>) current;
        target.clear();
        target.addAll((Collection<?>) value);
      } else {
        if (value == null && field.getType().isPrimitive()) {
          continue; // cannot assign null to a primitive field
        }
        ReflectionUtils.setField(field, entity, value);
      }
    }

    resolveSharedValues(entity);

    var moves = treeParent != null || treeChildren != null;
    var placement = moves
        ? tree.patch(entity, treeParent != null, valueOf(fields, treeParent), treeChildren != null, valueOf(fields, treeChildren))
        : null;

    var saved = repository.save(fixPatch(entity));
    if (moves) {
      tree.apply(placement, saved);
    }
    return saved;
  }

  /** A body has no {@link CountOf} numbers, which must not reset the stored ones. */
  private void keepCounts(E entity, ID id) {
    var fields = StoredCounts.fieldsOf(getEntityClass());
    if (!fields.isEmpty()) {
      var stored = Hibernate.unproxy(entityManager.find(getEntityClass(), id));
      fields.forEach(field -> ReflectionUtils.setField(field, entity, ReflectionUtils.getField(field, stored)));
    }
  }

  /** A body leaves out what its sender was never shown, which must not clear it. */
  private void keepHidden(E entity, ID id) {
    var type = Hibernate.getClass(entity);
    var hidden = hiddenFields.computeIfAbsent(
        type, t -> HiddenFields.of(t, entityManager.getMetamodel().managedType(t), objectMapper()));
    if (!hidden.fields().isEmpty()) {
      hidden.keep(Hibernate.unproxy(entity), Hibernate.unproxy(entityManager.find(getEntityClass(), id)));
    }
  }

  private static Object valueOf(Map<String, Object> fields, Field field) {
    return field == null ? null : fields.get(field.getName());
  }

  /** The tree this entity is part of, or {@code null} if it has no {@link ForgeTree} fields. */
  private EntityTree tree() {
    return EntityTree.of(getEntityClass(), entityManager, new PatchReferenceResolver(entityManager, objectMapper()));
  }

  /**
   * Names of the properties Jackson would deserialise on {@code clazz}, i.e. what a POST or PUT body can set.
   * Properties marked {@code @JsonIgnore}, {@code @JsonProperty(access = READ_ONLY)}, listed in a class-level
   * {@code @JsonIgnoreProperties} or without any mutator are left out. Both the JSON name and the Java field name
   * are included, since PATCH looks fields up by name.
   */
  private Set<String> writableProperties(Class<?> clazz) {
    var config = objectMapper().getDeserializationConfig();
    var description = config.introspect(config.constructType(clazz));
    var ignored = config.getDefaultPropertyIgnorals(clazz, description.getClassInfo()).findIgnoredForDeserialization();

    var names = new HashSet<String>();
    for (var property : description.findProperties()) {
      if (property.getMutator() == null || ignored.contains(property.getName())) {
        continue;
      }
      names.add(property.getName());
      names.add(property.getInternalName());
    }
    return names;
  }

  /**
   * Sets the ID on the given entity.
   * Must be implemented by generated services to handle different ID types and field names.
   *
   * @param entity the entity to set the ID on
   * @param id     the ID value
   */
  protected abstract void setId(E entity, ID id);

  /**
   * Returns the class of the entity handled by this service.
   *
   * @return the entity class
   */
  public abstract Class<E> getEntityClass();


  /**
   * Counts the total number of entities.
   *
   * @return the total count
   */
  public long count() {
    return repository.count();
  }

  /**
   * Finds a page of entities.
   *
   * @param pageable pagination information
   * @return a page of entities
   */
  public Page<E> findAll(Pageable pageable) {
    return repository.findAll(pageable);
  }

  /**
   * Finds all entities in the given order.
   *
   * @param sort the sort criteria
   * @return a sorted list of all entities
   */
  public List<E> findAll(Sort sort) {
    return repository.findAll(sort);
  }

  /**
   * Finds all entities.
   *
   * @return a list of all entities
   */
  public List<E> findAll() {
    return repository.findAll();
  }

  /**
   * Deletes an entity by its ID.
   *
   * @param id the ID of the entity to delete
   * @throws EntityNotFoundException if the entity with the given ID does not exist
   */
  @Transactional
  public void deleteById(ID id) {
    var entity = repository.findById(id).orElseThrow(EntityNotFoundException::new);

    repository.delete(entity);
  }
}
