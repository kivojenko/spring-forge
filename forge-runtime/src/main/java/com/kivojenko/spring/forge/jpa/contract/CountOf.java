package com.kivojenko.spring.forge.jpa.contract;

import com.fasterxml.jackson.annotation.JacksonAnnotationsInside;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Keeps a whole-number column filled with how many rows an association of the entity holds, recounted on a schedule.
 *
 * <pre>{@code
 * @CountOf(value = "products", cron = "0 0 3 * * *")
 * private int numberOfProducts;
 * }</pre>
 *
 * <p>The property is read-only in JSON, and a {@code PUT} keeps the stored number. {@link StoredCounts} recounts
 * between two runs.
 *
 * <p>The schedule needs {@code @EnableScheduling} in the application. If the application has a ShedLock
 * {@code LockProvider}, one instance of it recounts at a time, as set by {@code counts.lock} in {@code springforge.yml}.
 * Without one every instance recounts, which is only repeated work: a number that is already right is not written.
 */
@Target(ElementType.FIELD)
@Retention(RetentionPolicy.RUNTIME)
@JacksonAnnotationsInside
@JsonProperty(access = JsonProperty.Access.READ_ONLY)
public @interface CountOf {

  /**
   * The association to count, or a path of them such as {@code "variations.ingredients"}, which counts each distinct
   * row at its end once. It starts at the entity having the field, also when a mapped superclass declares it.
   */
  String value();

  /**
   * When to recount, as in {@link org.springframework.scheduling.annotation.Scheduled#cron()}: six fields starting with
   * the seconds, {@code ${...}} placeholders, or {@code "-"} for never. Every midnight by default.
   */
  String cron() default "0 0 0 * * *";

  /**
   * The name of the ShedLock lock held while recounting on schedule, with {@code ${...}} placeholders. By default
   * {@code CountOf_}, the entity and the field, e.g. {@code CountOf_Brand.numberOfProducts}.
   *
   * <p>Counts with the same name and cron are recounted together under one lock.
   */
  String lockName() default "";
}
