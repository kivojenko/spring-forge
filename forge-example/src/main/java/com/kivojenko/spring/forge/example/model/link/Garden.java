package com.kivojenko.spring.forge.example.model.link;

import com.kivojenko.spring.forge.annotation.WithRestController;
import com.kivojenko.spring.forge.annotation.endpoint.WithEndpoints;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.ArrayList;
import java.util.List;

/**
 * Children that point back at their parent: none of the setters links them, so saving depends on the generated
 * service doing it.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@Entity
@Table(name = "gardens")
@WithRestController
public class Garden {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  private String name;

  @OneToMany(mappedBy = "garden", cascade = CascadeType.ALL, orphanRemoval = true)
  @Builder.Default
  @WithEndpoints
  private List<GardenBed> beds = new ArrayList<>();

  /** Shares the garden's primary key, so it cannot be saved without the link. */
  @OneToOne(mappedBy = "garden", cascade = CascadeType.ALL, orphanRemoval = true)
  private GardenPlan plan;

  @Embedded
  @Builder.Default
  private GardenNotes notes = new GardenNotes();

  /** Not saved through the garden, so never linked. */
  @OneToMany(mappedBy = "garden")
  @Builder.Default
  private List<GardenVisit> visits = new ArrayList<>();
}
