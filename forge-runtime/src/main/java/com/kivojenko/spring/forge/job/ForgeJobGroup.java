package com.kivojenko.spring.forge.job;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Gives every {@link ForgeJob} of a class an endpoint below a common path, and one at that path running all of them in
 * the order their schedules have within a day.
 */
@Documented
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
public @interface ForgeJobGroup {

  /** The path below {@code jobs.path}. */
  String value();
}
