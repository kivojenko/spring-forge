package com.kivojenko.spring.forge.example.model.count;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Entity
@Table(name = "hobbies")
public class Hobby {
  @Id
  private String name;
}
