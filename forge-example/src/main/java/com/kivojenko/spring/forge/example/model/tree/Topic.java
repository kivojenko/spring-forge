package com.kivojenko.spring.forge.example.model.tree;

import com.kivojenko.spring.forge.annotation.WithRestController;
import com.kivojenko.spring.forge.jpa.contract.ForgeTree;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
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

import java.util.HashSet;
import java.util.Set;

/** A tree whose parent and children are sent and received as {@code {"id": ...}}. */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@Entity
@Table(name = "topics")
@WithRestController
public class Topic {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  private String name;

  @ForgeTree
  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "parent_id")
  private Topic parent;

  @ForgeTree
  @OneToMany(mappedBy = "parent")
  @Builder.Default
  private Set<Topic> children = new HashSet<>();
}
