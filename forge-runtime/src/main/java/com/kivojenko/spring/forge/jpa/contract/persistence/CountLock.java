package com.kivojenko.spring.forge.jpa.contract.persistence;

import com.kivojenko.spring.forge.jpa.contract.CountOf;

/** Keeps the instances of an application from recounting {@link CountOf} columns at the same time. */
public interface CountLock {

  /** Every instance recounts. */
  CountLock NONE = new CountLock() {
    @Override
    public boolean isActive() {
      return false;
    }

    @Override
    public void run(String name, Runnable work) {
      work.run();
    }
  };

  /** Whether {@link #run} takes a lock at all. */
  boolean isActive();

  /** Runs the work holding the lock of that name, or does nothing if another instance holds it. */
  void run(String name, Runnable work);
}
