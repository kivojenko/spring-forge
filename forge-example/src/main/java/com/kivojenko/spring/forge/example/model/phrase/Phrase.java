package com.kivojenko.spring.forge.example.model.phrase;

import com.kivojenko.spring.forge.annotation.WithRestController;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** A text kept once, with its translation: entities refer to it by {@code {"text": ...}}. */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@Entity
@Table(name = "phrases")
@WithRestController
public class Phrase {
  @Id
  private String text;

  private String estonian;
}
