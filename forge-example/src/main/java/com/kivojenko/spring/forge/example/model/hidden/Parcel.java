package com.kivojenko.spring.forge.example.model.hidden;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.kivojenko.spring.forge.annotation.WithRestController;
import jakarta.persistence.CascadeType;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Has fields that the API does not return, or does not accept. */
@Getter
@Setter
@Entity
@Table(name = "parcels")
@WithRestController
public class Parcel {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  private String label;
  private String eMail;
  private boolean isFragile;

  @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(nullable = false)
  private Sender sender;

  @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
  private String pin;

  @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
  @ElementCollection
  private List<String> notes = new ArrayList<>();

  @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
  @OneToMany(mappedBy = "parcel", cascade = CascadeType.ALL, orphanRemoval = true)
  private Set<ParcelItem> items = new HashSet<>();

  @JsonProperty(access = JsonProperty.Access.READ_ONLY)
  private String status = "NEW";

  @JsonIgnore
  private int attempts;

  @JsonIgnore
  private Instant registeredAt = Instant.now();
}
