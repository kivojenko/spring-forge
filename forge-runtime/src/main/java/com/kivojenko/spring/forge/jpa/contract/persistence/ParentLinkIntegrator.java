package com.kivojenko.spring.forge.jpa.contract.persistence;

import org.hibernate.boot.Metadata;
import org.hibernate.boot.spi.BootstrapContext;
import org.hibernate.engine.spi.SessionFactoryImplementor;
import org.hibernate.event.spi.EventType;
import org.hibernate.event.spi.MergeContext;
import org.hibernate.event.spi.MergeEvent;
import org.hibernate.event.spi.MergeEventListener;
import org.hibernate.event.spi.PersistContext;
import org.hibernate.event.spi.PersistEvent;
import org.hibernate.event.spi.PersistEventListener;
import org.hibernate.integrator.spi.Integrator;

/**
 * Makes Hibernate point the children an entity is saved with back at it, before the save: on every {@code persist} and
 * {@code merge}, and so on every {@code save} of a repository. See {@link ParentLinker} for which children.
 *
 * <p>Found by Hibernate through {@code META-INF/services}. The Hibernate property {@value #ENABLED} set to
 * {@code false} turns it off.
 */
public final class ParentLinkIntegrator implements Integrator {
  /** In a Spring Boot application: {@code spring.jpa.properties.forge.parent_links}. */
  public static final String ENABLED = "forge.parent_links";

  @Override
  public void integrate(Metadata metadata, BootstrapContext context, SessionFactoryImplementor sessionFactory) {
    if ("false".equalsIgnoreCase(String.valueOf(sessionFactory.getProperties().get(ENABLED)))) {
      return;
    }
    var listener = new Listener(new ParentLinker());
    var listeners = sessionFactory.getEventEngine().getListenerRegistry();
    listeners.prependListeners(EventType.PERSIST, listener);
    listeners.prependListeners(EventType.MERGE, listener);
  }

  /** The overloads with a context are the cascades of a save whose whole graph was linked when it started. */
  private record Listener(ParentLinker linker) implements PersistEventListener, MergeEventListener {
    @Override
    public void onPersist(PersistEvent event) {
      linker.link(event.getFactory().getMetamodel(), event.getObject());
    }

    @Override
    public void onPersist(PersistEvent event, PersistContext context) {}

    @Override
    public void onMerge(MergeEvent event) {
      linker.link(event.getFactory().getMetamodel(), event.getOriginal());
    }

    @Override
    public void onMerge(MergeEvent event, MergeContext context) {}
  }
}
