package com.kivojenko.spring.forge.example.model.count;

import com.kivojenko.spring.forge.annotation.WithJpaRepository;
import jakarta.persistence.Entity;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.util.HashSet;
import java.util.Set;

@Getter
@Setter
@Entity
@Table(name = "unions")
@WithJpaRepository
public class Union extends Counted {
  @ManyToMany
  private Set<ClubMember> members = new HashSet<>();
}
