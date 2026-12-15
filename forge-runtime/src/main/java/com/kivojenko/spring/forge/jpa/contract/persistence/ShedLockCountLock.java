package com.kivojenko.spring.forge.jpa.contract.persistence;

import net.javacrumbs.shedlock.core.DefaultLockingTaskExecutor;
import net.javacrumbs.shedlock.core.LockConfiguration;
import net.javacrumbs.shedlock.core.LockProvider;
import net.javacrumbs.shedlock.core.LockingTaskExecutor;

import java.time.Duration;
import java.time.Instant;

/** Takes the locks with ShedLock. */
final class ShedLockCountLock implements CountLock {
  private final LockingTaskExecutor executor;
  private final Duration atMostFor;
  private final Duration atLeastFor;

  ShedLockCountLock(LockProvider provider, Duration atMostFor, Duration atLeastFor) {
    this.executor = new DefaultLockingTaskExecutor(provider);
    this.atMostFor = atMostFor;
    this.atLeastFor = atLeastFor;
    // Rejects wrong durations now and not at the first recount
    configuration("CountOf");
  }

  @Override
  public boolean isActive() {
    return true;
  }

  @Override
  public void run(String name, Runnable work) {
    executor.executeWithLock(work, configuration(name));
  }

  private LockConfiguration configuration(String name) {
    return new LockConfiguration(Instant.now(), name, atMostFor, atLeastFor);
  }
}
