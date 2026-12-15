package com.kivojenko.spring.forge.example.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.kivojenko.spring.forge.example.WithPostgres;
import com.kivojenko.spring.forge.example.model.link.Garden;
import com.kivojenko.spring.forge.example.model.link.GardenBed;
import com.kivojenko.spring.forge.example.model.link.GardenForgeRepository;
import com.kivojenko.spring.forge.example.model.link.GardenForgeService;
import com.kivojenko.spring.forge.example.model.link.GardenPlant;
import com.kivojenko.spring.forge.example.model.link.GardenVisit;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.PersistenceContext;
import org.hibernate.SessionFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Children saved through their parent get the reference back to it, which their foreign key is written from. */
@SpringBootTest
public class ParentLinksTest extends WithPostgres {

  @Autowired GardenForgeService service;
  @Autowired GardenForgeRepository repository;
  @Autowired EntityManagerFactory emf;
  @PersistenceContext EntityManager em;
  @Autowired TransactionTemplate tx;

  @AfterEach
  void deleteGardens() {
    for (var table : List.of("garden_visits", "garden_remarks", "garden_plans", "garden_plants", "garden_beds", "gardens")) {
      jdbcTemplate.update("DELETE FROM " + table);
    }
  }

  private JsonNode send(MockHttpServletRequestBuilder request, String body) throws Exception {
    var response = mockMvc.perform(request.contentType(MediaType.APPLICATION_JSON).content(body))
        .andExpect(status().is2xxSuccessful()).andReturn().getResponse().getContentAsString();
    return objectMapper.readTree(response);
  }

  private long create(String body) throws Exception {
    return send(post("/gardens"), body).get("id").asLong();
  }

  private List<String> beds(long garden) {
    return jdbcTemplate.queryForList("SELECT name FROM garden_beds WHERE garden_id = ? ORDER BY name", String.class, garden);
  }

  private List<String> plants(long garden) {
    return jdbcTemplate.queryForList(
        "SELECT p.name FROM garden_plants p JOIN garden_beds b ON b.id = p.bed_id WHERE b.garden_id = ? ORDER BY p.name",
        String.class, garden);
  }

  @Test
  void createLinksChildrenAtEveryLevel() throws Exception {
    var id = create("""
        {"name": "Kitchen", "beds": [{"name": "A", "plants": [{"name": "Basil"}, {"name": "Mint"}]}, {"name": "B"}]}""");

    assertEquals(List.of("A", "B"), beds(id));
    assertEquals(List.of("Basil", "Mint"), plants(id));
  }

  @Test
  void createLinksAChildSharingThePrimaryKey() throws Exception {
    var id = create("""
        {"name": "Planned", "plan": {"title": "Spring"}}""");

    assertEquals("Spring", jdbcTemplate.queryForObject("SELECT title FROM garden_plans WHERE garden_id = ?", String.class, id));
  }

  @Test
  void createLinksChildrenOfAnEmbeddedObjectToItsOwner() throws Exception {
    var id = create("""
        {"name": "Noted", "notes": {"summary": "s", "remarks": [{"text": "shady"}]}}""");

    assertEquals("shady", jdbcTemplate.queryForObject("SELECT text FROM garden_remarks WHERE garden_id = ?", String.class, id));
  }

  @Test
  void updateLinksNewChildrenAndKeepsExistingOnes() throws Exception {
    var created = send(post("/gardens"), """
        {"name": "Old", "beds": [{"name": "A"}, {"name": "B"}]}""");
    var id = created.get("id").asLong();
    var kept = created.get("beds").get(0);

    send(put("/gardens/{id}", id), """
        {"name": "New", "beds": [{"id": %d, "name": "A2"}, {"name": "C", "plants": [{"name": "Sage"}]}]}"""
        .formatted(kept.get("id").asLong()));

    assertEquals(List.of("A2", "C"), beds(id));
    assertEquals(List.of("Sage"), plants(id));
    assertEquals("A2", jdbcTemplate.queryForObject("SELECT name FROM garden_beds WHERE id = ?", String.class, kept.get("id").asLong()));
  }

  @Test
  void patchLinksNewChildren() throws Exception {
    var id = create("""
        {"name": "Patched", "beds": [{"name": "A"}]}""");

    send(patch("/gardens/{id}", id), """
        {"beds": [{"name": "D", "plants": [{"name": "Thyme"}]}], "plan": {"title": "Autumn"}}""");

    assertEquals(List.of("D"), beds(id));
    assertEquals(List.of("Thyme"), plants(id));
    assertEquals("Autumn", jdbcTemplate.queryForObject("SELECT title FROM garden_plans WHERE garden_id = ?", String.class, id));
  }

  @Test
  void addingAChildLinksItsOwnChildren() throws Exception {
    var id = create("""
        {"name": "Grown"}""");

    send(post("/gardens/{id}/beds", id), """
        {"name": "E", "plants": [{"name": "Dill"}]}""");

    assertEquals(List.of("E"), beds(id));
    assertEquals(List.of("Dill"), plants(id));
  }

  @Test
  void savingWithoutTheServiceLinksToo() {
    var saved = repository.save(garden("Saved"));
    var persisted = garden("Persisted");
    tx.executeWithoutResult(status -> em.persist(persisted));

    assertEquals(List.of("Saved bed"), beds(saved.getId()));
    assertEquals(List.of("Saved plant"), plants(saved.getId()));
    assertEquals(List.of("Persisted bed"), beds(persisted.getId()));
    assertEquals(List.of("Persisted plant"), plants(persisted.getId()));
  }

  private static Garden garden(String name) {
    var plant = GardenPlant.builder().name(name + " plant").build();
    var bed = GardenBed.builder().name(name + " bed").plants(List.of(plant)).build();
    return Garden.builder().name(name).beds(List.of(bed)).build();
  }

  @Test
  void childrenNotSavedThroughTheParentAreLeftAlone() {
    var visit = GardenVisit.builder().visitor("Ann").build();
    tx.executeWithoutResult(status -> {
      var garden = service.create(Garden.builder().name("Visited").build());
      garden.getVisits().add(visit);
      service.patch(garden.getId(), Map.of("name", "Renamed"));
    });

    assertNull(visit.getGarden());
  }

  @Test
  void patchDoesNotLoadChildrenItDoesNotTouch() throws Exception {
    var id = create("""
        {"name": "Lazy", "beds": [{"name": "A", "plants": [{"name": "Basil"}]}]}""");
    var statistics = emf.unwrap(SessionFactory.class).getStatistics();
    statistics.setStatisticsEnabled(true);
    statistics.clear();

    service.patch(id, Map.of("name", "Still lazy"));

    assertEquals(0, statistics.getEntityStatistics("com.kivojenko.spring.forge.example.model.link.GardenPlant").getLoadCount());
    assertEquals(0, statistics.getEntityStatistics("com.kivojenko.spring.forge.example.model.link.GardenBed").getLoadCount());
  }
}
