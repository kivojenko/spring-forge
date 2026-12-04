package com.kivojenko.spring.forge.example.model.filter;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.kivojenko.spring.forge.annotation.WithRestController;
import com.kivojenko.spring.forge.annotation.filter.FilterField;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import java.util.HashSet;
import java.util.Set;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Presence filters whose {@code targetField} crosses one or more collections: {@code false} must mean that no
 * element holds a value (a {@code NOT EXISTS}), not that some element holds none.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@Entity
@Table(name = "pantries")
@WithRestController
public class Pantry {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  private String name;

  // Single-valued: favouriteSpice.id is null / is not null
  @ManyToOne
  @JoinColumn(name = "favourite_spice_id")
  @FilterField(name = "hasFavouriteSpice", targetField = "id", isPresent = true)
  private Spice favouriteSpice;

  @OneToMany(mappedBy = "pantry")
  @JsonIgnore
  @Builder.Default
  // One collection: shelves.any().id
  @FilterField(name = "hasShelves", targetField = "id", isPresent = true)
  // Two collections: shelves.any().jars.any().id
  @FilterField(name = "hasJars", targetField = "jars.id", isPresent = true)
  // Two collections and a nullable leaf: shelves.any().jars.any().spice.id
  @FilterField(name = "hasSpices", targetField = "jars.spice.id", isPresent = true)
  private Set<PantryShelf> shelves = new HashSet<>();
}
