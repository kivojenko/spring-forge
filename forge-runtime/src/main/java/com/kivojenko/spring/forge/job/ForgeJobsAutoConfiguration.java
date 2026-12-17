package com.kivojenko.spring.forge.job;

import com.kivojenko.spring.forge.jpa.contract.persistence.ForgeSettings;
import net.javacrumbs.shedlock.core.LockProvider;
import org.aopalliance.intercept.MethodInterceptor;
import org.springframework.aop.framework.autoproxy.AbstractBeanFactoryAwareAdvisingPostProcessor;
import org.springframework.aop.support.DefaultPointcutAdvisor;
import org.springframework.aop.support.annotation.AnnotationMatchingPointcut;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.io.ResourceLoader;
import org.springframework.http.ResponseEntity;
import org.springframework.scheduling.annotation.ScheduledAnnotationBeanPostProcessor;
import org.springframework.util.ReflectionUtils;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.time.Duration;

/** Locks, schedules and serves the {@link ForgeJob} methods of the application. */
@AutoConfiguration
public class ForgeJobsAutoConfiguration {
  private static final String ENABLED = "jobs.lock.enabled";

  @Bean
  ForgeJobs forgeJobs(
      ConfigurableListableBeanFactory beanFactory,
      Environment environment,
      ResourceLoader loader,
      ObjectProvider<ScheduledAnnotationBeanPostProcessor> scheduling,
      ObjectProvider<JobWrapper> wrapper,
      JobLock lock
  ) {
    var settings = new ForgeSettings(environment, loader.getClassLoader());
    return new ForgeJobs(
        beanFactory, environment, scheduling, wrapper, lock,
        settings.get("jobs.lock.name", String.class).orElse("{class}_{method}"),
        settings.get("jobs.lock.at-most-for", Duration.class).orElse(Duration.ofMinutes(10))
    );
  }

  /** Proxies the beans having jobs. Asks for {@link ForgeJobs} only when one is called, after all beans are there. */
  @Bean
  static AbstractBeanFactoryAwareAdvisingPostProcessor forgeJobProxies(ObjectProvider<ForgeJobs> jobs) {
    return new Proxies(invocation -> jobs.getObject().invoke(invocation));
  }

  private static final class Proxies extends AbstractBeanFactoryAwareAdvisingPostProcessor {
    private Proxies(MethodInterceptor interceptor) {
      advisor = new DefaultPointcutAdvisor(new AnnotationMatchingPointcut(null, ForgeJob.class, true), interceptor);
      // The lock is taken before the transaction of the job begins, and released after it ended
      setBeforeExistingAdvisors(true);
      setProxyTargetClass(true);
    }
  }

  @Configuration(proxyBeanMethods = false)
  @ConditionalOnClass(LockProvider.class)
  static class WithShedLock {

    @Bean
    JobLock forgeJobLock(ObjectProvider<LockProvider> providers, Environment environment, ResourceLoader loader) {
      var settings = new ForgeSettings(environment, loader.getClassLoader());
      var enabled = settings.get(ENABLED, Boolean.class);
      if (!enabled.orElse(true)) {
        return JobLock.NONE;
      }
      var provider = enabled.isPresent() ? providers.getObject() : providers.getIfUnique();
      return provider == null ? JobLock.NONE : new ShedLockJobLock(
          provider, settings.get("jobs.lock.at-least-for", Duration.class).orElse(Duration.ZERO)
      );
    }
  }

  @Configuration(proxyBeanMethods = false)
  @ConditionalOnMissingClass("net.javacrumbs.shedlock.core.LockProvider")
  static class WithoutShedLock {

    @Bean
    JobLock forgeJobLock(Environment environment, ResourceLoader loader) {
      if (new ForgeSettings(environment, loader.getClassLoader()).get(ENABLED, Boolean.class).orElse(false)) {
        throw new IllegalStateException(ENABLED + " is true, but ShedLock is not on the classpath");
      }
      return JobLock.NONE;
    }
  }

  @Configuration(proxyBeanMethods = false)
  @ConditionalOnClass(RequestMappingHandlerMapping.class)
  @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
  static class Endpoints {

    @Bean
    SmartInitializingSingleton forgeJobEndpoints(
        ForgeJobs jobs,
        @Qualifier("requestMappingHandlerMapping") ObjectProvider<RequestMappingHandlerMapping> mappings,
        Environment environment,
        ResourceLoader loader
    ) {
      var base = new ForgeSettings(environment, loader.getClassLoader()).get("jobs.path", String.class);
      return () -> base.map(Job::trim).filter(path -> !path.isEmpty()).ifPresent(path -> {
        var mapping = mappings.getObject();
        var method = ReflectionUtils.findMethod(Endpoint.class, "run");
        jobs.paths().forEach(job -> mapping.registerMapping(
            RequestMappingInfo.paths("/" + path + "/" + job).methods(RequestMethod.POST)
                .options(mapping.getBuilderConfiguration()).build(),
            new Endpoint(jobs, job), method
        ));
      });
    }
  }

  /** The handler of one path. */
  record Endpoint(ForgeJobs jobs, String path) {

    public ResponseEntity<Void> run() {
      jobs.run(path);
      return jobs.isBackground(path) ? ResponseEntity.accepted().build() : ResponseEntity.ok().build();
    }
  }
}
