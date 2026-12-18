package com.kivojenko.spring.forge.jpa.contract;

import com.kivojenko.spring.forge.jpa.contract.persistence.CountLock;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.metamodel.Attribute;
import jakarta.persistence.metamodel.EntityType;
import jakarta.persistence.metamodel.ManagedType;
import jakarta.persistence.metamodel.PluralAttribute;
import jakarta.persistence.metamodel.SingularAttribute;
import org.hibernate.Hibernate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.core.env.Environment;
import org.springframework.orm.jpa.SharedEntityManagerCreator;
import org.springframework.scheduling.annotation.ScheduledAnnotationBeanPostProcessor;
import org.springframework.scheduling.annotation.SchedulingConfigurer;
import org.springframework.scheduling.config.ScheduledTaskRegistrar;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.ReflectionUtils;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/**
 * Recounts the {@link CountOf} columns: on their schedules, and on demand through this bean.
 *
 * <p>A recount takes one query for all rows of an entity and writes only the numbers that changed.
 */
public final class StoredCounts implements SmartInitializingSingleton, SchedulingConfigurer {
  private static final Logger log = LoggerFactory.getLogger(StoredCounts.class);
  private static final int MAX_IDS = 1000;
  /** The length of the name column in the table ShedLock documents. Longer names never get a lock. */
  private static final int MAX_LOCK_NAME = 64;

  private final ObjectProvider<EntityManagerFactory> entityManagerFactory;
  private final ObjectProvider<PlatformTransactionManager> transactionManager;
  private final ObjectProvider<ScheduledAnnotationBeanPostProcessor> scheduling;
  private final Environment environment;
  private final CountLock lock;
  private final boolean scheduled;

  private EntityManager entityManager;
  private List<Count> counts = List.of();

  public StoredCounts(
      ObjectProvider<EntityManagerFactory> entityManagerFactory,
      ObjectProvider<PlatformTransactionManager> transactionManager,
      ObjectProvider<ScheduledAnnotationBeanPostProcessor> scheduling,
      Environment environment,
      CountLock lock
  ) {
    this(entityManagerFactory, transactionManager, scheduling, environment, lock, true);
  }

  /**
   * @param scheduled whether this instance recounts on the {@code cron}s ({@code counts.enabled}); else only when
   *                  asked, as by {@link #recountAll}
   */
  public StoredCounts(
      ObjectProvider<EntityManagerFactory> entityManagerFactory,
      ObjectProvider<PlatformTransactionManager> transactionManager,
      ObjectProvider<ScheduledAnnotationBeanPostProcessor> scheduling,
      Environment environment,
      CountLock lock,
      boolean scheduled
  ) {
    this.entityManagerFactory = entityManagerFactory;
    this.transactionManager = transactionManager;
    this.scheduling = scheduling;
    this.environment = environment;
    this.lock = lock;
    this.scheduled = scheduled;
  }

  /** Recounts every {@link CountOf} column of the application. */
  public void recountAll() {
    counts.forEach(this::recount);
  }

  /** Recounts the {@link CountOf} columns of all entities of a type, e.g. after an import. */
  public void recount(Class<?> type) {
    of(type).forEach(this::recount);
  }

  /**
   * Recounts the {@link CountOf} columns of one entity, setting them on the managed instance. Inside a transaction its
   * unsaved changes are counted too.
   */
  public void recount(Class<?> type, Object id) {
    inTransaction(em -> of(type).forEach(count -> {
      var entity = em.find(count.entity(), id);
      if (entity != null) {
        var number = em.createQuery(count.one(), Long.class).setParameter("id", id).getSingleResult();
        ReflectionUtils.setField(count.field(), Hibernate.unproxy(entity), count.convert(number));
      }
    }));
  }

  private List<Count> of(Class<?> type) {
    var found = counts.stream().filter(count -> count.entity().isAssignableFrom(type)).toList();
    if (found.isEmpty()) {
      throw new IllegalArgumentException(type.getName() + " has no @CountOf field");
    }
    return found;
  }

  private void recount(Count count) {
    inTransaction(em -> {
      var changed = em.createQuery(count.changed(), Object[].class).getResultList();
      var idsByNumber = changed.stream()
          .collect(Collectors.groupingBy(row -> (Long) row[1], Collectors.mapping(row -> row[0], Collectors.toList())));
      idsByNumber.forEach((number, ids) -> {
        for (int from = 0; from < ids.size(); from += MAX_IDS) {
          em.createQuery(count.update())
              .setParameter("number", count.convert(number))
              .setParameter("ids", ids.subList(from, Math.min(ids.size(), from + MAX_IDS)))
              .executeUpdate();
        }
      });
      log.info("Recounted {}: {} changed", count.name(), changed.size());
    });
  }

  private void inTransaction(Consumer<EntityManager> work) {
    new TransactionTemplate(transactionManager.getObject()).executeWithoutResult(status -> work.accept(entityManager));
  }

  @Override
  public void afterSingletonsInstantiated() {
    var factory = entityManagerFactory.getIfUnique();
    if (factory == null) {
      return;
    }
    var found = new ArrayList<Count>();
    for (var type : factory.getMetamodel().getEntities()) {
      for (var field : fieldsOf(type.getJavaType())) {
        // A subclass shares the column of the entity it inherits it from
        if (!isInheritedFromEntity(type, field)) {
          found.add(Count.of(type, field, environment));
        }
      }
    }
    if (found.isEmpty()) {
      return;
    }
    entityManager = SharedEntityManagerCreator.createSharedEntityManager(factory);
    // Parsed once here, so that a wrong path fails the start and not the first night
    inTransaction(em -> found.forEach(count -> em.createQuery(count.changed(), Object[].class)));
    counts = List.copyOf(found);
    if (!scheduled) {
      return;
    }
    found.stream().filter(Count::isScheduled).forEach(this::checkLockName);
    if (scheduling.stream().findAny().isEmpty() && found.stream().anyMatch(Count::isScheduled)) {
      log.warn("@CountOf columns are not recounted: the application has no @EnableScheduling");
    }
  }

  private void checkLockName(Count count) {
    if (lock.isActive() && count.lockName().length() > MAX_LOCK_NAME) {
      throw new IllegalStateException("The lock name " + count.lockName() + " is longer than " + MAX_LOCK_NAME
          + " characters: set a shorter lockName in the @CountOf on " + count.name());
    }
    if (!lock.isActive() && !count.field().getAnnotation(CountOf.class).lockName().isEmpty()) {
      log.warn("{} has a lockName, but is recounted without a lock: there is no single ShedLock LockProvider, or "
          + "counts.lock.enabled is false", count.name());
    }
  }

  /** Counts sharing a cron run one after another; one that fails does not stop the rest. */
  @Override
  public void configureTasks(ScheduledTaskRegistrar registrar) {
    if (!scheduled) {
      return;
    }
    Map<String, List<Count>> byCron = new LinkedHashMap<>();
    counts.stream().filter(Count::isScheduled)
        .forEach(count -> byCron.computeIfAbsent(count.cron(), cron -> new ArrayList<>()).add(count));
    byCron.forEach((cron, due) -> {
      var byLock = due.stream()
          .collect(Collectors.groupingBy(Count::lockName, LinkedHashMap::new, Collectors.toList()));
      registrar.addCronTask(
          () -> byLock.forEach((name, together) -> logFailure(
              "take the lock " + name,
              () -> lock.run(name, () -> together.forEach(
                  count -> logFailure("recount " + count.name(), () -> recount(count))))
          )),
          cron
      );
    });
  }

  private static void logFailure(String action, Runnable work) {
    try {
      work.run();
    } catch (RuntimeException e) {
      log.error("Could not {}", action, e);
    }
  }

  static List<Field> fieldsOf(Class<?> type) {
    var fields = new ArrayList<Field>();
    ReflectionUtils.doWithFields(type, field -> {
      ReflectionUtils.makeAccessible(field);
      fields.add(field);
    }, field -> field.isAnnotationPresent(CountOf.class));
    return fields;
  }

  private static boolean isInheritedFromEntity(EntityType<?> type, Field field) {
    for (var parent = type.getSupertype(); parent != null; parent = parent.getSupertype()) {
      if (parent instanceof EntityType<?> && field.getDeclaringClass().isAssignableFrom(parent.getJavaType())) {
        return true;
      }
    }
    return false;
  }

  /**
   * @param changed selects id and number of the rows whose column is not that number
   * @param update  sets {@code :number} on the rows {@code :ids}
   * @param one     counts for the row {@code :id}
   */
  private record Count(
      Class<?> entity, Field field, String cron, String lockName, String changed, String update, String one
  ) {

    static Count of(EntityType<?> type, Field field, Environment environment) {
      var annotation = field.getAnnotation(CountOf.class);
      var name = type.getJavaType().getName() + "." + field.getName();
      var column = "e." + field.getName();
      var joins = new StringBuilder();
      var last = join(type, annotation.value(), joins, name);
      var from = " from " + type.getName() + " e" + joins;
      var count = "count(distinct " + last + ")";
      var result = new Count(
          type.getJavaType(),
          field,
          environment.resolveRequiredPlaceholders(annotation.cron()),
          annotation.lockName().isEmpty()
              ? "CountOf_" + type.getName() + "." + field.getName()
              : environment.resolveRequiredPlaceholders(annotation.lockName()),
          "select id(e), " + count + from + " group by id(e), " + column
              + " having " + column + " is null or " + column + " <> " + count,
          "update " + type.getName() + " e set " + column + " = :number where id(e) in (:ids)",
          "select " + count + from + " where id(e) = :id"
      );
      result.convert(0L);
      return result;
    }

    /** Appends the joins along {@code path} and returns the alias of the last one. */
    private static String join(ManagedType<?> type, String path, StringBuilder joins, String name) {
      var from = "e";
      var number = 0;
      var segments = path.split("\\.");
      for (int i = 0; i < segments.length; i++) {
        var attribute = attribute(type, segments[i], path, name);
        var target = attribute instanceof PluralAttribute<?, ?, ?> plural
            ? plural.getElementType()
            : ((SingularAttribute<?, ?>) attribute).getType();
        var isLast = i == segments.length - 1;
        if (attribute.getPersistentAttributeType() == Attribute.PersistentAttributeType.EMBEDDED && !isLast) {
          from += "." + segments[i];
        } else if (attribute.isAssociation() || attribute.isCollection()) {
          var alias = "j" + number++;
          joins.append(" left join ").append(from).append('.').append(segments[i]).append(' ').append(alias);
          from = alias;
        } else {
          throw new IllegalStateException("@CountOf(\"" + path + "\") on " + name + ": '" + segments[i] + "' is not an association");
        }
        type = target instanceof ManagedType<?> managed ? managed : null;
      }
      return from;
    }

    private static Attribute<?, ?> attribute(ManagedType<?> type, String segment, String path, String name) {
      try {
        if (type != null) {
          return type.getAttribute(segment);
        }
      } catch (IllegalArgumentException e) {
        // reported below
      }
      throw new IllegalStateException("@CountOf(\"" + path + "\") on " + name + ": there is no '" + segment + "'"
          + (type == null ? "" : " in " + type.getJavaType().getSimpleName()));
    }

    String name() {
      return entity.getSimpleName() + "." + field.getName();
    }

    boolean isScheduled() {
      return !ScheduledTaskRegistrar.CRON_DISABLED.equals(cron);
    }

    Object convert(Long number) {
      var type = field.getType();
      if (type == long.class || type == Long.class) {
        return number;
      }
      if (type == int.class || type == Integer.class) {
        return Math.toIntExact(number);
      }
      throw new IllegalStateException("@CountOf on " + entity.getName() + "." + field.getName() + " needs an int or a long");
    }
  }
}
