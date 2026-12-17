package com.kivojenko.spring.forge.job;

/**
 * A bean of this type runs around every {@link ForgeJob}, inside its lock and outside its transaction: to mark log
 * lines, say, or to measure. It replaces the two lines Forge logs otherwise.
 */
@FunctionalInterface
public interface JobWrapper {

  /**
   * @param name what the job is called, see {@link ForgeJob#name()}
   * @param work the job; what it throws should be passed on
   */
  void run(String name, Runnable work);
}
