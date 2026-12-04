package com.kivojenko.spring.forge.example.model.filter;

import com.kivojenko.spring.forge.annotation.WithRestController;
import com.kivojenko.spring.forge.annotation.filter.FilterField;
import com.kivojenko.spring.forge.annotation.filter.FilterSearchField;
import com.kivojenko.spring.forge.annotation.filter.StringMatchMode;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import java.util.ArrayList;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.Setter;

/**
 * Accent-insensitive string filters ({@code accentInsensitive = true}): {@code madara} finds {@code MÁDARA},
 * and {@code mádara} finds {@code Madara}.
 */
@Getter
@Setter
@RequiredArgsConstructor
@AllArgsConstructor
@Builder
@Entity
@Table(name = "cosmetics")
@WithRestController
public class Cosmetic {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  // ?brand=madara — accent- and case-insensitive
  // ?brandExact=Mádara — accent-insensitive but case-sensitive
  // ?brands=madara&brands=biore — several values, any of them
  // ?label=… — shared with line, either target matches
  @FilterField(stringMatchMode = StringMatchMode.CONTAINS_IGNORE_CASE, accentInsensitive = true)
  @FilterField(name = "brandExact", stringMatchMode = StringMatchMode.EQUALS, accentInsensitive = true)
  @FilterField(name = "brands", stringMatchMode = StringMatchMode.EQUALS_ANY_IGNORE_CASE, accentInsensitive = true)
  @FilterField(name = "label", stringMatchMode = StringMatchMode.CONTAINS_IGNORE_CASE, accentInsensitive = true)
  @FilterSearchField(stringMatchMode = StringMatchMode.CONTAINS_IGNORE_CASE, accentInsensitive = true)
  private String brand;

  @FilterField(name = "label", stringMatchMode = StringMatchMode.CONTAINS_IGNORE_CASE, accentInsensitive = true)
  private String line;

  // No accentInsensitive — accents still matter, exactly as before
  @FilterField(stringMatchMode = StringMatchMode.CONTAINS_IGNORE_CASE)
  private String origin;

  // An element collection: filtered element-wise, searched through a join subquery
  @ElementCollection
  @CollectionTable(name = "cosmetic_aliases", joinColumns = @JoinColumn(name = "cosmetic_id"))
  @Column(name = "alias")
  @Builder.Default
  @FilterField(stringMatchMode = StringMatchMode.STARTS_WITH_IGNORE_CASE, accentInsensitive = true)
  @FilterSearchField(stringMatchMode = StringMatchMode.CONTAINS_IGNORE_CASE, accentInsensitive = true)
  private List<String> aliases = new ArrayList<>();
}
