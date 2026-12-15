package com.kivojenko.spring.forge.example.model.link;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Embeddable;
import jakarta.persistence.OneToMany;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.HashSet;
import java.util.Set;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@Embeddable
public class GardenNotes {
  private String summary;

  @OneToMany(mappedBy = "garden", cascade = CascadeType.ALL)
  @Builder.Default
  private Set<GardenRemark> remarks = new HashSet<>();
}
