package com.kivojenko.spring.forge.jpa.contract.persistence;

import com.kivojenko.spring.forge.jpa.contract.SharedValueResolver;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.FlushMode;
import org.hibernate.Hibernate;
import org.hibernate.Session;
import org.hibernate.engine.spi.SessionFactoryImplementor;
import org.hibernate.event.spi.EventType;
import org.hibernate.event.spi.MergeContext;
import org.hibernate.event.spi.MergeEvent;
import org.hibernate.event.spi.MergeEventListener;
import org.hibernate.event.spi.PersistContext;
import org.hibernate.event.spi.PersistEvent;
import org.hibernate.event.spi.PersistEventListener;
import org.springframework.aop.support.AopUtils;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.core.ResolvableType;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Applies the application's {@link SharedValueResolver}s to the entities being saved, on every {@code persist} and
 * {@code merge}. Without such beans it does nothing.
 */
public final class SharedValues implements SmartInitializingSingleton, PersistEventListener, MergeEventListener {
  private final ObjectProvider<SharedValueResolver<?>> beans;
  private final ObjectProvider<EntityManagerFactory> factories;
  private final SavedGraph graph = new SavedGraph();
  private Map<Class<?>, SharedValueResolver<Object>> resolvers = Map.of();

  SharedValues(ObjectProvider<SharedValueResolver<?>> beans, ObjectProvider<EntityManagerFactory> factories) {
    this.beans = beans;
    this.factories = factories;
  }

  @Override
  public void afterSingletonsInstantiated() {
    var found = new HashMap<Class<?>, SharedValueResolver<Object>>();
    for (var bean : beans) {
      @SuppressWarnings("unchecked")
      var resolver = (SharedValueResolver<Object>) bean;
      var beanClass = AopUtils.getTargetClass(bean);
      var type = ResolvableType.forClass(beanClass).as(SharedValueResolver.class).getGeneric().resolve();
      if (type == null) {
        throw new IllegalStateException(
            beanClass.getName() + " does not say which type it resolves: implement SharedValueResolver<T> in a class, not a lambda");
      }
      if (found.put(type, resolver) != null) {
        throw new IllegalStateException("More than one SharedValueResolver for " + type.getName());
      }
    }
    if (found.isEmpty()) {
      return;
    }
    resolvers = Map.copyOf(found);
    for (var factory : factories) {
      var listeners = factory.unwrap(SessionFactoryImplementor.class).getEventEngine().getListenerRegistry();
      listeners.prependListeners(EventType.PERSIST, this);
      listeners.prependListeners(EventType.MERGE, this);
    }
  }

  /** Whether fields of this type are resolved. */
  public boolean handles(Class<?> type) {
    return resolvers.containsKey(type);
  }

  /** Resolves the shared values of {@code entity} and of everything saved along with it. */
  public void resolve(Session session, Object entity) {
    if (resolvers.isEmpty()) {
      return;
    }
    graph.walk(session.getEntityManagerFactory().getMetamodel(), entity, (link, owner, holder, value) -> {
      var resolver = link.attribute().isCollection() || link.mappedBy() != null
          ? null
          : resolvers.get(link.target().getJavaType());
      if (resolver == null || value == null || !Hibernate.isInitialized(value) || session.contains(value)) {
        return;
      }
      SavedGraph.write(link.member(), holder, withoutFlush(session, () -> resolver.resolve(Hibernate.unproxy(value))));
    });
  }

  /** A query of the resolver must not write the entity that still refers to the unresolved value. */
  private static Object withoutFlush(Session session, Supplier<Object> action) {
    var mode = session.getHibernateFlushMode();
    session.setHibernateFlushMode(FlushMode.MANUAL);
    try {
      return action.get();
    } finally {
      session.setHibernateFlushMode(mode);
    }
  }

  @Override
  public void onPersist(PersistEvent event) {
    resolve(event.getSession(), event.getObject());
  }

  @Override
  public void onMerge(MergeEvent event) {
    resolve(event.getSession(), event.getOriginal());
  }

  // The cascades of a save whose whole graph was resolved when it started

  @Override
  public void onPersist(PersistEvent event, PersistContext context) {}

  @Override
  public void onMerge(MergeEvent event, MergeContext context) {}
}
