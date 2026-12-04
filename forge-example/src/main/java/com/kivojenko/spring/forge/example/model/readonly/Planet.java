package com.kivojenko.spring.forge.example.model.readonly;

import com.kivojenko.spring.forge.annotation.GetOrCreate;
import com.kivojenko.spring.forge.annotation.WithRestController;
import com.kivojenko.spring.forge.annotation.endpoint.WithEndpoints;
import com.kivojenko.spring.forge.jpa.contract.HasName;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.util.HashSet;
import java.util.Set;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import lombok.ToString;

/**
 * A read-only REST resource: {@code @WithRestController(readOnly = true)} exposes only the read endpoints.
 * The {@code @GetOrCreate} and the write association endpoints of {@code @WithEndpoints} are not generated on
 * the controller, while the generated service still offers them to hand-written code.
 */
@Getter
@Setter
@ToString
@RequiredArgsConstructor
@AllArgsConstructor
@Builder
@Entity
@Table(name = "planets")
@WithRestController(readOnly = true)
@GetOrCreate
public class Planet implements HasName {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(nullable = false, unique = true)
  private String name;

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "galaxy_id")
  @WithEndpoints
  @ToString.Exclude
  private Galaxy galaxy;

  @ManyToMany(fetch = FetchType.LAZY)
  @JoinTable(
      name = "planet_planet_tags",
      joinColumns = @JoinColumn(name = "planet_id"),
      inverseJoinColumns = @JoinColumn(name = "planet_tag_id")
  )
  @WithEndpoints
  @Builder.Default
  @ToString.Exclude
  private Set<PlanetTag> tags = new HashSet<>();
}
