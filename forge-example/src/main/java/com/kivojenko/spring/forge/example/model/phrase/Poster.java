package com.kivojenko.spring.forge.example.model.phrase;

import com.kivojenko.spring.forge.annotation.WithRestController;
import com.kivojenko.spring.forge.annotation.endpoint.WithEndpoints;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.ArrayList;
import java.util.List;

/** Refers to {@link Phrase}s directly, from an embeddable and from its lines. */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@Entity
@Table(name = "posters")
@WithRestController
public class Poster {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  private String code;

  @ManyToOne(cascade = {CascadeType.PERSIST, CascadeType.MERGE})
  @JoinColumn(name = "title")
  private Phrase title;

  /** Does not cascade, so an unsaved phrase could not be referred to. */
  @ManyToOne
  @JoinColumn(name = "comment")
  private Phrase comment;

  @Embedded
  private PosterFooter footer;

  @OneToMany(mappedBy = "poster", cascade = CascadeType.ALL, orphanRemoval = true)
  @Builder.Default
  @WithEndpoints
  private List<PosterLine> lines = new ArrayList<>();
}
