package com.kivojenko.spring.forge.jpa.contract;

/**
 * Says how a value that many entities refer to, such as a translation kept once per text, is reused.
 *
 * <p>With a Spring bean of this type, every {@code @ManyToOne} and {@code @OneToOne} field of type {@code T} of an
 * entity that is being saved, or of one saved along with it, gets the stored value before the save, whether or not the
 * field cascades. Values that are already managed are left as they are, and saving a {@code T} itself does not come
 * here.
 *
 * @param <T> the entity type of the shared value
 */
@FunctionalInterface
public interface SharedValueResolver<T> {

  /**
   * Returns the stored value to use for {@code value}, saving it first if it is new.
   *
   * <p>Nothing is flushed while this runs: a query does not see changes that were not written yet.
   *
   * @param value what the field was given; never {@code null}, and not managed
   * @return the managed value, or {@code null} to clear the field
   */
  T resolve(T value);
}
