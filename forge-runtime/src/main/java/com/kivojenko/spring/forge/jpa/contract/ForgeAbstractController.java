package com.kivojenko.spring.forge.jpa.contract;

import jakarta.validation.Valid;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/**
 * Abstract base implementation of controller without POST create endpoints that delegates to a {@link ForgeService}.
 * Used when the entity is abstract or creation via POST is not supported.
 * Extends {@link ForgeReadOnlyController} with update, patch and delete endpoints.
 *
 * @param <E>  the entity type
 * @param <ID> the ID type
 * @param <R>  the repository type
 * @param <S>  the service type
 */
@RestController
public abstract class ForgeAbstractController<E, ID, R extends JpaRepository<E, ID>, S extends ForgeService<E, ID, R>>
    extends ForgeReadOnlyController<E, ID, R, S> {

  /**
   * Delegates to {@link ForgeService#update(Object, Object)}.
   *
   * @param id the ID of the entity to update
   * @param entity the entity with updated fields
   * @return the updated entity
   */
  @PutMapping("/{id}")
  @ResponseStatus(code = HttpStatus.CREATED)
  public E update(@PathVariable(name = "id") ID id, @Valid @RequestBody E entity) {
    return service.update(id, entity);
  }

  /**
   * Delegates to {@link ForgeService#update(Object, Object)} using the HTTP PATCH method.
   * Semantically this behaves as an update operation; partial update semantics are
   * determined by the service implementation.
   *
   * @param id the ID of the entity to update
   * @param fields the fields to update
   * @return the updated entity
   */
  @PatchMapping("/{id}")
  public E patch(@PathVariable(name = "id") ID id, @RequestBody java.util.Map<String, Object> fields) {
    return service.patch(id, fields);
  }

  /**
   * Delegates to {@link ForgeService#deleteById(Object)}.
   *
   * @param id the ID of the entity to delete
   */
  @DeleteMapping("/{id}")
  @ResponseStatus(code = HttpStatus.NO_CONTENT)
  public void delete(@PathVariable(name = "id") ID id) {
    service.deleteById(id);
  }
}
