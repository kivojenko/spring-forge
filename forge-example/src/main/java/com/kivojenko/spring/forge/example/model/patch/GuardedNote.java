package com.kivojenko.spring.forge.example.model.patch;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.kivojenko.spring.forge.annotation.WithRestController;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.Setter;

/**
 * Fields a client must not set: PATCH skips them just like POST and PUT do.
 */
@Getter
@Setter
@RequiredArgsConstructor
@AllArgsConstructor
@Builder
@Entity
@Table(name = "guarded_notes")
@WithRestController
@JsonIgnoreProperties(value = "approvedBy", allowGetters = true)
public class GuardedNote {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  private String text;

  @JsonIgnore
  private String secret;

  @JsonProperty(access = JsonProperty.Access.READ_ONLY)
  private String createdBy;

  private String approvedBy;
}
