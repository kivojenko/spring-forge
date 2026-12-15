package com.kivojenko.spring.forge.example.model.count;

import com.kivojenko.spring.forge.jpa.contract.CountOf;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.MappedSuperclass;
import lombok.Getter;
import lombok.Setter;

/** Declares a count of an association that each subclass maps itself. */
@Getter
@Setter
@MappedSuperclass
public abstract class Counted {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  private String name;

  @CountOf(value = "members", cron = "${example.counts.cron:-}")
  private Integer numberOfMembers;
}
