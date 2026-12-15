package com.kivojenko.spring.forge.example.controller;

import com.kivojenko.spring.forge.example.WithPostgres;
import com.kivojenko.spring.forge.example.model.link.Garden;
import com.kivojenko.spring.forge.example.model.link.GardenBed;
import com.kivojenko.spring.forge.example.model.link.GardenForgeRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertThrows;

@SpringBootTest(properties = "spring.jpa.properties.forge.parent_links=false")
public class ParentLinksDisabledTest extends WithPostgres {

  @Autowired GardenForgeRepository repository;

  @Test
  void childrenAreNotLinkedWhenTurnedOff() {
    var garden = Garden.builder().name("Off").beds(List.of(GardenBed.builder().name("A").build())).build();

    assertThrows(DataIntegrityViolationException.class, () -> repository.save(garden));
  }
}
