package com.kivojenko.spring.forge.jpa.contract.persistence;

import jakarta.persistence.metamodel.ManagedType;
import jakarta.persistence.metamodel.Metamodel;
import jakarta.persistence.metamodel.SingularAttribute;
import org.hibernate.Hibernate;

/**
 * Points the children an entity is saved with back at it.
 *
 * <p>The foreign key of a {@code mappedBy} association is written from the child's reference to its parent, which
 * Jackson and builders leave empty. Starting from the given entity, this follows every association that cascades
 * {@code PERSIST} or {@code MERGE}, i.e. exactly what saving the entity also saves, and sets that reference on the
 * children of each {@code @OneToMany(mappedBy)} and {@code @OneToOne(mappedBy)} it meets. Children held by an
 * embeddable belong to the entity embedding it.
 *
 * <p>Nothing is loaded to do so: a lazy association that was not read cannot have received new children.
 */
final class ParentLinker {
  private final SavedGraph graph = new SavedGraph();

  void link(Metamodel metamodel, Object entity) {
    graph.walk(metamodel, entity, (link, owner, holder, value) -> {
      if (!link.cascades() || link.mappedBy() == null) {
        return;
      }
      for (var child : SavedGraph.elements(value)) {
        if (child != null && Hibernate.isInitialized(child)) {
          setParent(link.target(), Hibernate.unproxy(child), link.mappedBy(), owner);
        }
      }
    });
  }

  /** @param path the child's attribute, which may lie inside its embeddables ({@code "details.parent"}) */
  private static void setParent(ManagedType<?> type, Object child, String path, Object parent) {
    var dot = path.indexOf('.');
    var attribute = type.getAttribute(dot < 0 ? path : path.substring(0, dot));
    var current = SavedGraph.read(attribute.getJavaMember(), child);
    if (dot >= 0) {
      if (current != null) {
        var embeddable = (ManagedType<?>) ((SingularAttribute<?, ?>) attribute).getType();
        setParent(embeddable, current, path.substring(dot + 1), parent);
      }
    } else if (current != parent) {
      SavedGraph.write(attribute.getJavaMember(), child, parent);
    }
  }
}
