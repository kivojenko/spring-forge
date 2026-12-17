package com.kivojenko.spring.forge.job;

import org.springframework.core.annotation.AliasFor;
import org.springframework.scheduling.annotation.Scheduled;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Runs a method on a schedule, in one instance of the application at a time, and lets it be started by a request.
 *
 * <pre>{@code
 * @ForgeJob(cron = "0 30 4 * * *", path = "stock")
 * public void refreshStock() { … }
 * }</pre>
 *
 * <p>The method takes no arguments and belongs to a bean. Like every proxied method it must not be private, and a call
 * from within the bean skips the lock and the {@link JobWrapper}.
 *
 * <p>The schedule needs {@code @EnableScheduling}, the lock a ShedLock {@code LockProvider}, and the endpoint
 * {@code jobs.path} in {@code springforge.yml}.
 */
@Documented
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Scheduled
public @interface ForgeJob {

  /**
   * When to run, as in {@link Scheduled#cron()}: six fields starting with the seconds, {@code ${...}} placeholders, or
   * {@code "-"} for only when asked to.
   */
  @AliasFor(annotation = Scheduled.class, attribute = "cron")
  String cron();

  /**
   * The path of the {@code POST} endpoint starting the job, below {@code jobs.path} and the path of the
   * {@link ForgeJobGroup}. In a group it is the name of the method by default, elsewhere there is no endpoint without
   * it.
   */
  String path() default "";

  /** Answers the request at once with {@code 202 Accepted} and runs the job in a thread of its own. */
  boolean background() default false;

  /** What the job is called in the log. The words of the method's name by default: {@code "Refresh stock"}. */
  String name() default "";

  /**
   * The name of the ShedLock lock, with {@code ${...}} placeholders. By default as {@code jobs.lock.name} says, or the
   * class and the method, e.g. {@code StockJob_refreshStock}.
   */
  String lockName() default "";

  /**
   * How long the lock is held if the instance dies, such as {@code "1h"} or {@code "PT1H"}, with {@code ${...}}
   * placeholders. Longer than the job ever takes; {@code jobs.lock.atMostFor} by default.
   */
  String lockAtMostFor() default "";
}
