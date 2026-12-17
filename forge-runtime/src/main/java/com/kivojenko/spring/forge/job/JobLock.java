package com.kivojenko.spring.forge.job;

import java.time.Duration;

/** Keeps the instances of an application from running a {@link ForgeJob} at the same time. */
interface JobLock {

  /** Every instance runs the job. */
  JobLock NONE = new JobLock() {
    @Override
    public boolean isActive() {
      return false;
    }

    @Override
    public boolean run(String name, Duration atMostFor, Runnable work) {
      work.run();
      return true;
    }
  };

  /** Whether {@link #run} takes a lock at all. */
  boolean isActive();

  /** Runs the work holding the lock of that name. Returns false, without running it, if the lock is held. */
  boolean run(String name, Duration atMostFor, Runnable work);
}
