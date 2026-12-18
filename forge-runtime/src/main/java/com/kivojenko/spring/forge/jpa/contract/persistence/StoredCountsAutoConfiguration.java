package com.kivojenko.spring.forge.jpa.contract.persistence;

import com.kivojenko.spring.forge.jpa.contract.CountOf;
import com.kivojenko.spring.forge.jpa.contract.StoredCounts;
import jakarta.persistence.EntityManagerFactory;
import net.javacrumbs.shedlock.core.LockProvider;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingClass;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.io.ResourceLoader;
import org.springframework.scheduling.annotation.ScheduledAnnotationBeanPostProcessor;
import org.springframework.transaction.PlatformTransactionManager;

import java.time.Duration;

/** Recounts the {@link CountOf} columns of the application. */
@AutoConfiguration
@ConditionalOnClass(name = {"org.hibernate.SessionFactory", "jakarta.persistence.EntityManagerFactory"})
public class StoredCountsAutoConfiguration {
  private static final String ENABLED = "counts.lock.enabled";

  @Bean
  StoredCounts forgeStoredCounts(
      ObjectProvider<EntityManagerFactory> entityManagerFactory,
      ObjectProvider<PlatformTransactionManager> transactionManager,
      ObjectProvider<ScheduledAnnotationBeanPostProcessor> scheduling,
      Environment environment,
      ResourceLoader loader,
      CountLock lock
  ) {
    var scheduled = new ForgeSettings(environment, loader.getClassLoader()).get("counts.enabled", Boolean.class);
    return new StoredCounts(entityManagerFactory, transactionManager, scheduling, environment, lock,
        scheduled.orElse(true));
  }

  @Configuration(proxyBeanMethods = false)
  @ConditionalOnClass(LockProvider.class)
  static class WithShedLock {

    @Bean
    CountLock forgeCountLock(ObjectProvider<LockProvider> providers, Environment environment, ResourceLoader loader) {
      var settings = new ForgeSettings(environment, loader.getClassLoader());
      var enabled = settings.get(ENABLED, Boolean.class);
      if (!enabled.orElse(true)) {
        return CountLock.NONE;
      }
      var provider = enabled.isPresent() ? providers.getObject() : providers.getIfUnique();
      return provider == null ? CountLock.NONE : new ShedLockCountLock(
          provider,
          settings.get("counts.lock.at-most-for", Duration.class).orElse(Duration.ofMinutes(10)),
          settings.get("counts.lock.at-least-for", Duration.class).orElse(Duration.ofSeconds(10))
      );
    }
  }

  @Configuration(proxyBeanMethods = false)
  @ConditionalOnMissingClass("net.javacrumbs.shedlock.core.LockProvider")
  static class WithoutShedLock {

    @Bean
    CountLock forgeCountLock(Environment environment, ResourceLoader loader) {
      if (new ForgeSettings(environment, loader.getClassLoader()).get(ENABLED, Boolean.class).orElse(false)) {
        throw new IllegalStateException(ENABLED + " is true, but ShedLock is not on the classpath");
      }
      return CountLock.NONE;
    }
  }
}
