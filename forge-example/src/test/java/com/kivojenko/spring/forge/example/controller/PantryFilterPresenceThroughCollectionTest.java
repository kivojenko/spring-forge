package com.kivojenko.spring.forge.example.controller;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kivojenko.spring.forge.example.WithPostgres;
import com.kivojenko.spring.forge.example.model.filter.Pantry;
import com.kivojenko.spring.forge.example.model.filter.PantryForgeRepository;
import com.kivojenko.spring.forge.example.model.filter.PantryJar;
import com.kivojenko.spring.forge.example.model.filter.PantryJarForgeRepository;
import com.kivojenko.spring.forge.example.model.filter.PantryShelf;
import com.kivojenko.spring.forge.example.model.filter.PantryShelfForgeRepository;
import com.kivojenko.spring.forge.example.model.filter.Spice;
import com.kivojenko.spring.forge.example.model.filter.SpiceForgeRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;

/**
 * Integration tests for {@code isPresent} filters whose {@code targetField} crosses collections
 * ({@code pantry.shelves.any().jars.any().spice.id}): {@code true} asks whether some element holds a value, and
 * {@code false} whether none does — so the two values always split the rows between them.
 */
@SpringBootTest
@AutoConfigureMockMvc
public class PantryFilterPresenceThroughCollectionTest extends WithPostgres {

  @Autowired
  private PantryForgeRepository pantryRepository;

  @Autowired
  private PantryShelfForgeRepository shelfRepository;

  @Autowired
  private PantryJarForgeRepository jarRepository;

  @Autowired
  private SpiceForgeRepository spiceRepository;

  @BeforeEach
  void setUp() {
    cleanUpPantries();
    var cumin = spiceRepository.save(Spice.builder().name("Cumin").build());

    // No shelves at all
    pantryRepository.save(Pantry.builder().name("Empty").build());

    // A shelf without jars
    var bare = pantryRepository.save(Pantry.builder().name("Bare shelf").build());
    shelfRepository.save(PantryShelf.builder().pantry(bare).build());

    // A jar without a spice
    var emptyJars = pantryRepository.save(Pantry.builder().name("Empty jars").build());
    var emptyJarsShelf = shelfRepository.save(PantryShelf.builder().pantry(emptyJars).build());
    jarRepository.save(PantryJar.builder().shelf(emptyJarsShelf).build());

    // A spice jar next to an empty one, and a second shelf without jars
    var stocked = pantryRepository.save(Pantry.builder().name("Stocked").favouriteSpice(cumin).build());
    var stockedShelf = shelfRepository.save(PantryShelf.builder().pantry(stocked).build());
    jarRepository.save(PantryJar.builder().shelf(stockedShelf).spice(cumin).build());
    jarRepository.save(PantryJar.builder().shelf(stockedShelf).build());
    shelfRepository.save(PantryShelf.builder().pantry(stocked).build());
  }

  @AfterEach
  void cleanUpPantries() {
    jarRepository.deleteAll();
    shelfRepository.deleteAll();
    pantryRepository.deleteAll();
    spiceRepository.deleteAll();
  }

  private void expectNames(String param, String value, String... names) throws Exception {
    mockMvc.perform(get("/pantries").param(param, value))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content", hasSize(names.length)))
        .andExpect(jsonPath("$.content[*].name", containsInAnyOrder((Object[]) names)));
  }

  @Test
  void shouldMatchPresenceThroughOneCollection() throws Exception {
    expectNames("hasShelves", "true", "Bare shelf", "Empty jars", "Stocked");
    expectNames("hasShelves", "false", "Empty");
  }

  @Test
  void shouldMatchPresenceThroughTwoCollections() throws Exception {
    expectNames("hasJars", "true", "Empty jars", "Stocked");
    expectNames("hasJars", "false", "Empty", "Bare shelf");
  }

  @Test
  void shouldMatchAbsenceOnlyWhenNoElementHoldsAValue() throws Exception {
    expectNames("hasSpices", "true", "Stocked");
    // Stocked also has a jar without a spice, but one of its jars holds one, so it is not absent
    expectNames("hasSpices", "false", "Empty", "Bare shelf", "Empty jars");
  }

  @Test
  void shouldCombineTrueAndFalseThroughCollections() throws Exception {
    mockMvc.perform(get("/pantries").param("hasJars", "true").param("hasSpices", "false"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content", hasSize(1)))
        .andExpect(jsonPath("$.content[0].name").value("Empty jars"));
  }

  @Test
  void shouldKeepIsNullForASingleValuedTarget() throws Exception {
    expectNames("hasFavouriteSpice", "true", "Stocked");
    expectNames("hasFavouriteSpice", "false", "Empty", "Bare shelf", "Empty jars");
  }
}
