package com.kivojenko.spring.forge.example.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.kivojenko.spring.forge.example.WithPostgres;
import com.kivojenko.spring.forge.example.model.tree.Topic;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** {@code @ForgeTree}: parent and children given and returned as {@code {"id": ...}}. */
@SpringBootTest
public class TreeTest extends WithPostgres {

  @AfterEach
  void deleteTopics() {
    jdbcTemplate.update("UPDATE topics SET parent_id = NULL");
    jdbcTemplate.update("DELETE FROM topics");
  }

  private JsonNode send(MockHttpServletRequestBuilder request, String body) throws Exception {
    return objectMapper.readTree(mockMvc.perform(request.contentType(MediaType.APPLICATION_JSON).content(body))
        .andExpect(status().is2xxSuccessful()).andReturn().getResponse().getContentAsString());
  }

  private void rejected(MockHttpServletRequestBuilder request, String body, String reason) throws Exception {
    var result = mockMvc.perform(request.contentType(MediaType.APPLICATION_JSON).content(body))
        .andExpect(status().isBadRequest()).andReturn();
    var message = result.getResponse().getErrorMessage();
    assertTrue(message != null && message.contains(reason), reason + " expected, but: " + message + ", " + result.getResolvedException());
  }

  private JsonNode read(long id) throws Exception {
    return objectMapper.readTree(
        mockMvc.perform(get("/topics/{id}", id)).andReturn().getResponse().getContentAsString());
  }

  private long topic(String name, Long parent) {
    return jdbcTemplate.queryForObject(
        "INSERT INTO topics (name, parent_id) VALUES (?, ?) RETURNING id", Long.class, name, parent);
  }

  private Long parentOf(long id) {
    return jdbcTemplate.queryForObject("SELECT parent_id FROM topics WHERE id = ?", Long.class, id);
  }

  private String nameOf(long id) {
    return jdbcTemplate.queryForObject("SELECT name FROM topics WHERE id = ?", String.class, id);
  }

  private static Set<Long> ids(JsonNode references) {
    var ids = new TreeSet<Long>();
    references.forEach(reference -> {
      assertEquals(1, reference.size(), "only the id is written: " + reference);
      ids.add(reference.get("id").asLong());
    });
    return ids;
  }

  @Test
  void readsParentAndChildrenAsIds() throws Exception {
    var root = topic("root", null);
    var middle = topic("middle", root);
    var leaf = topic("leaf", middle);

    var json = read(middle);

    assertEquals(objectMapper.readTree("{\"id\": " + root + "}"), json.get("parent"));
    assertEquals(Set.of(leaf), ids(json.get("children")));
    assertTrue(read(root).get("parent").isNull());
  }

  @Test
  void jackson2WritesTheSame() {
    var root = Topic.builder().id(1L).name("root").build();
    var topic = Topic.builder().id(2L).parent(root).children(Set.of(Topic.builder().id(3L).build())).build();

    JsonNode json = objectMapper.valueToTree(topic);

    assertEquals("{\"id\":1}", json.get("parent").toString());
    assertEquals("[{\"id\":3}]", json.get("children").toString());
  }

  @Test
  void createPlacesItBetweenParentAndChildren() throws Exception {
    var root = topic("root", null);
    var a = topic("a", root);
    var b = topic("b", null);

    var json = send(post("/topics"), """
        {"name": "new", "parent": {"id": %d}, "children": [{"id": %d}, {"id": %d}]}""".formatted(root, a, b));

    var id = json.get("id").asLong();
    assertEquals(root, json.get("parent").get("id").asLong());
    assertEquals(Set.of(a, b), ids(json.get("children")));
    assertEquals(root, parentOf(id));
    assertEquals(id, parentOf(a));
    assertEquals(id, parentOf(b));
    assertEquals(List.of("root", "a", "b"), List.of(nameOf(root), nameOf(a), nameOf(b)));
  }

  @Test
  void putMakesTheGivenChildrenItsOnlyOnes() throws Exception {
    var topic = topic("t", null);
    var dropped = topic("dropped", topic);
    var kept = topic("kept", topic);
    var added = topic("added", null);

    var json = send(put("/topics/{id}", topic), """
        {"name": "t2", "children": [{"id": %d}, {"id": %d}]}""".formatted(kept, added));

    assertEquals(Set.of(kept, added), ids(json.get("children")));
    assertEquals(Set.of(kept, added), ids(read(topic).get("children")));
    assertEquals(null, parentOf(dropped));
    assertEquals("kept", nameOf(kept));
    assertEquals("t2", nameOf(topic));
  }

  @Test
  void putWithoutChildrenKeepsThem() throws Exception {
    var topic = topic("t", null);
    var child = topic("child", topic);

    var json = send(put("/topics/{id}", topic), "{\"name\": \"t2\"}");

    assertEquals(topic, parentOf(child));
    assertEquals(Set.of(child), ids(json.get("children")));
  }

  @Test
  void patchMovesAndReleases() throws Exception {
    var root = topic("root", null);
    var topic = topic("t", null);
    var child = topic("child", topic);
    var other = topic("other", null);

    send(patch("/topics/{id}", topic), "{\"parent\": {\"id\": %d}}".formatted(root));
    assertEquals(root, parentOf(topic));
    assertEquals(topic, parentOf(child));

    send(patch("/topics/{id}", topic), "{\"children\": [{\"id\": %d}]}".formatted(other));
    assertEquals(null, parentOf(child));
    assertEquals(topic, parentOf(other));
    assertEquals("other", nameOf(other));
    assertEquals(root, parentOf(topic));

    send(patch("/topics/{id}", topic), "{\"parent\": null, \"children\": []}");
    assertEquals(null, parentOf(topic));
    assertEquals(null, parentOf(other));
  }

  @Test
  void loopsAreRejected() throws Exception {
    var root = topic("root", null);
    var middle = topic("middle", root);
    var leaf = topic("leaf", middle);

    for (var request : List.of(patch("/topics/{id}", root), put("/topics/{id}", root))) {
      rejected(request, "{\"name\": \"x\", \"parent\": {\"id\": %d}}".formatted(leaf), "cannot be");
    }
    rejected(patch("/topics/{id}", root), "{\"parent\": {\"id\": %d}}".formatted(root), "cannot be");
    rejected(patch("/topics/{id}", leaf), "{\"children\": [{\"id\": %d}]}".formatted(root), "cannot be");
    rejected(patch("/topics/{id}", leaf), "{\"children\": [{\"id\": %d}]}".formatted(leaf), "cannot be");
    rejected(post("/topics"), """
        {"name": "x", "parent": {"id": %d}, "children": [{"id": %d}]}""".formatted(leaf, root), "cannot be");

    assertEquals(null, parentOf(root));
    assertEquals(root, parentOf(middle));
    assertEquals(middle, parentOf(leaf));
    assertEquals("root", nameOf(root));
  }

  @Test
  void unknownOrMissingIdsAreRejected() throws Exception {
    var topic = topic("t", null);

    for (var request : List.of(post("/topics"), put("/topics/{id}", topic), patch("/topics/{id}", topic))) {
      rejected(request, "{\"name\": \"x\", \"parent\": {\"id\": -1}}", "-1 not found");
    }
    for (var request : List.of(post("/topics"), put("/topics/{id}", topic), patch("/topics/{id}", topic))) {
      rejected(request, "{\"name\": \"x\", \"children\": [{\"id\": -1}]}", "-1 not found");
    }
    for (var request : List.of(post("/topics"), put("/topics/{id}", topic), patch("/topics/{id}", topic))) {
      rejected(request, "{\"name\": \"x\", \"parent\": {\"name\": \"no id\"}}", "given by their id");
    }
  }
}
