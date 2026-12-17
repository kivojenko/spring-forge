package com.kivojenko.spring.forge.job;

import org.aopalliance.intercept.MethodInterceptor;
import org.aopalliance.intercept.MethodInvocation;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.aop.framework.autoproxy.AutoProxyUtils;
import org.springframework.aop.support.AopUtils;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.core.MethodIntrospector;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.annotation.AnnotationUtils;
import org.springframework.core.env.Environment;
import org.springframework.scheduling.annotation.ScheduledAnnotationBeanPostProcessor;
import org.springframework.util.ClassUtils;
import org.springframework.util.ReflectionUtils;

import java.lang.reflect.Method;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/** The {@link ForgeJob} methods of the application, to start them by their path. */
public final class ForgeJobs implements SmartInitializingSingleton, MethodInterceptor {
  private static final Logger log = LoggerFactory.getLogger(ForgeJobs.class);
  /** The length of the name column in the table ShedLock documents. Longer names never get a lock. */
  private static final int MAX_LOCK_NAME = 64;

  private final ConfigurableListableBeanFactory beanFactory;
  private final Environment environment;
  private final ObjectProvider<ScheduledAnnotationBeanPostProcessor> scheduling;
  private final ObjectProvider<JobWrapper> wrapper;
  private final JobLock lock;
  private final String lockPattern;
  private final Duration lockAtMostFor;

  private final Map<Key, Job> jobs = new ConcurrentHashMap<>();
  /** What runs at each path: a job, or those of a group in order. */
  private final Map<String, List<Started>> byPath = new LinkedHashMap<>();
  private boolean searched;

  /** A method inherited by several classes is a job of each. */
  private record Key(Method method, Class<?> type) {}

  /** A job with the proxy it is called on. */
  private record Started(Job job, Object bean, Method method) {}

  ForgeJobs(
      ConfigurableListableBeanFactory beanFactory,
      Environment environment,
      ObjectProvider<ScheduledAnnotationBeanPostProcessor> scheduling,
      ObjectProvider<JobWrapper> wrapper,
      JobLock lock,
      String lockPattern,
      Duration lockAtMostFor
  ) {
    this.beanFactory = beanFactory;
    this.environment = environment;
    this.scheduling = scheduling;
    this.wrapper = wrapper;
    this.lock = lock;
    this.lockPattern = lockPattern;
    this.lockAtMostFor = lockAtMostFor;
  }

  /**
   * Runs the job at a path, or the jobs of the group there one after another until one fails. A job whose lock is held
   * is skipped, and one that runs in the background is only started.
   *
   * @param path as in the URL, without {@code jobs.path}: {@code "product/refreshStock"}
   * @throws IllegalArgumentException if nothing has that path
   */
  public void run(String path) {
    var found = byPath.get(Job.trim(path));
    if (found == null) {
      throw new IllegalArgumentException("There is no job at " + path + ", only at " + byPath.keySet());
    }
    found.forEach(started -> {
      Runnable work = () -> ReflectionUtils.invokeMethod(started.method(), started.bean());
      if (!started.job().background()) {
        work.run();
        return;
      }
      Thread.ofPlatform().daemon().name("job-" + started.job().method().getName()).start(() -> {
        try {
          work.run();
        } catch (RuntimeException | Error e) {
          log.error("Job {} failed", started.job().name(), e);
        }
      });
    });
  }

  /** Whether the path only starts something. */
  boolean isBackground(String path) {
    return byPath.get(path).stream().allMatch(started -> started.job().background());
  }

  List<String> paths() {
    afterSingletonsInstantiated();
    return List.copyOf(byPath.keySet());
  }

  /** Around every call of a job, whoever makes it. */
  @Override
  public Object invoke(MethodInvocation invocation) {
    var type = ClassUtils.getUserClass(invocation.getThis());
    var job = jobOf(AopUtils.getMostSpecificMethod(invocation.getMethod(), type), type);
    var ran = lock.run(job.lockName(), job.lockAtMostFor(), () -> wrapper.getIfAvailable(() -> ForgeJobs::logged)
        .run(job.name(), () -> proceed(invocation)));
    if (!ran) {
      log.debug("Skipped job {}: the lock {} is held", job.name(), job.lockName());
    }
    return null;
  }

  private static void logged(String name, Runnable work) {
    var started = Instant.now();
    log.info("Starting job {}", name);
    try {
      work.run();
    } finally {
      log.info("Ended job {} after {}", name, Duration.between(started, Instant.now()));
    }
  }

  private static void proceed(MethodInvocation invocation) {
    try {
      invocation.proceed();
    } catch (Throwable e) {
      throw ForgeJobs.<RuntimeException>asIs(e);
    }
  }

  /** Throws a checked exception on without wrapping it. */
  @SuppressWarnings("unchecked")
  static <T extends Throwable> RuntimeException asIs(Throwable e) throws T {
    throw (T) e;
  }

  private Job jobOf(Method method, Class<?> type) {
    return jobs.computeIfAbsent(new Key(method, type), key -> Job.of(method, type, environment, lockPattern, lockAtMostFor));
  }

  /** Called by Spring, or earlier by whoever needs the paths: beans are called back in no useful order. */
  @Override
  public void afterSingletonsInstantiated() {
    if (searched) {
      return;
    }
    searched = true;
    var found = new ArrayList<Started>();
    for (var name : beanFactory.getBeanDefinitionNames()) {
      if (!beanFactory.getBeanDefinition(name).isSingleton() || beanFactory.getBeanDefinition(name).isAbstract()) {
        continue;
      }
      var type = AutoProxyUtils.determineTargetClass(beanFactory, name);
      if (type == null || !AnnotationUtils.isCandidateClass(type, ForgeJob.class)) {
        continue;
      }
      var user = ClassUtils.getUserClass(type);
      MethodIntrospector.selectMethods(
          user, (ReflectionUtils.MethodFilter) method -> AnnotatedElementUtils.hasAnnotation(method, ForgeJob.class)
      ).forEach(method -> {
        var bean = beanFactory.getBean(name);
        var invocable = AopUtils.selectInvocableMethod(method, bean.getClass());
        ReflectionUtils.makeAccessible(invocable);
        found.add(new Started(jobOf(method, user), bean, invocable));
      });
    }
    found.sort(Comparator.<Started, LocalDateTime>comparing(started -> started.job().firstRun())
        .thenComparing(started -> started.job().method().getName()));
    checkLockNames(found);
    found.stream().filter(started -> started.job().path() != null)
        .forEach(started -> add(started.job().path(), List.of(started)));
    found.stream().filter(started -> started.job().group() != null)
        .collect(Collectors.groupingBy(started -> started.job().group(), LinkedHashMap::new, Collectors.toList()))
        .forEach(this::add);
    if (scheduling.stream().findAny().isEmpty() && found.stream().anyMatch(started -> started.job().isScheduled())) {
      log.warn("@ForgeJob methods do not run on schedule: the application has no @EnableScheduling");
    }
  }

  private void add(String path, List<Started> started) {
    var other = byPath.putIfAbsent(path, started);
    if (other != null) {
      throw new IllegalStateException("Both " + other.getFirst().job().method() + " and "
          + started.getFirst().job().method() + " have the job path " + path);
    }
  }

  private void checkLockNames(List<Started> found) {
    if (!lock.isActive()) {
      return;
    }
    var byName = new LinkedHashMap<String, Job>();
    for (var started : found) {
      var job = started.job();
      if (job.lockName().length() > MAX_LOCK_NAME) {
        throw new IllegalStateException("The lock name " + job.lockName() + " is longer than " + MAX_LOCK_NAME
            + " characters: set a shorter lockName in the @ForgeJob on " + job.method());
      }
      var other = byName.putIfAbsent(job.lockName(), job);
      if (other != null) {
        log.info("{} and {} share the lock {}, so they never run together", other.name(), job.name(), job.lockName());
      }
    }
  }
}
