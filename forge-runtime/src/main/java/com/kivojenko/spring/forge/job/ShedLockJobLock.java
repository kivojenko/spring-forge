package com.kivojenko.spring.forge.job;

import net.javacrumbs.shedlock.core.DefaultLockingTaskExecutor;
import net.javacrumbs.shedlock.core.LockConfiguration;
import net.javacrumbs.shedlock.core.LockProvider;
import net.javacrumbs.shedlock.core.LockingTaskExecutor;

import java.time.Duration;
import java.time.Instant;

/** Takes the locks with ShedLock. */
final class ShedLockJobLock implements JobLock {
  private final LockingTaskExecutor executor;
  private final Duration atLeastFor;

  ShedLockJobLock(LockProvider provider, Duration atLeastFor) {
    this.executor = new DefaultLockingTaskExecutor(provider);
    this.atLeastFor = atLeastFor;
  }

  @Override
  public boolean isActive() {
    return true;
  }

  @Override
  public boolean run(String name, Duration atMostFor, Runnable work) {
    var ran = new boolean[1];
    LockingTaskExecutor.Task task = () -> {
      ran[0] = true;
      work.run();
    };
    try {
      executor.executeWithLock(task, new LockConfiguration(Instant.now(), name, atMostFor, atLeastFor));
    } catch (Throwable e) {
      throw ForgeJobs.<RuntimeException>asIs(e);
    }
    return ran[0];
  }
}
