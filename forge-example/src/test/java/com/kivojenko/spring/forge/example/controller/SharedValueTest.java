package com.kivojenko.spring.forge.example.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.kivojenko.spring.forge.example.WithPostgres;
import com.kivojenko.spring.forge.example.model.phrase.Phrase;
import com.kivojenko.spring.forge.example.model.phrase.Poster;
import com.kivojenko.spring.forge.example.model.phrase.PosterForgeRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** A bean of {@code SharedValueResolver<Phrase>} makes every field holding a phrase reuse the stored one. */
@SpringBootTest
public class SharedValueTest extends WithPostgres {

  @Autowired PosterForgeRepository repository;

  @BeforeEach
  void storedPhrase() {
    jdbcTemplate.update("INSERT INTO phrases (text, estonian) VALUES ('Hello', 'Tere')");
  }

  @AfterEach
  void deleteAll() {
    for (var table : List.of("poster_lines", "posters", "phrases")) {
      jdbcTemplate.update("DELETE FROM " + table);
    }
  }

  private JsonNode send(MockHttpServletRequestBuilder request, String body) throws Exception {
    return objectMapper.readTree(mockMvc.perform(request.contentType(MediaType.APPLICATION_JSON).content(body))
        .andExpect(status().is2xxSuccessful()).andReturn().getResponse().getContentAsString());
  }

  private Map<String, Object> poster(long id) {
    return jdbcTemplate.queryForMap("SELECT title, comment, footer_note, code FROM posters WHERE id = ?", id);
  }

  private List<String> lines(long id) {
    return jdbcTemplate.queryForList("SELECT phrase FROM poster_lines WHERE poster_id = ? ORDER BY phrase", String.class, id);
  }

  private void helloIsIntact() {
    assertEquals("Tere", jdbcTemplate.queryForObject("SELECT estonian FROM phrases WHERE text = 'Hello'", String.class));
  }

  @Test
  void createReusesAndCreatesPhrasesEverywhere() throws Exception {
    var json = send(post("/posters"), """
        {"title": {"text": "Hello"}, "comment": {"text": "New"}, "footer": {"note": {"text": "Hello"}},
         "lines": [{"phrase": {"text": "Hello"}}, {"phrase": {"text": "New"}}]}""");

    var id = json.get("id").asLong();
    assertEquals("Tere", json.get("title").get("estonian").asText());
    assertEquals("Hello", poster(id).get("title"));
    assertEquals("New", poster(id).get("comment"));
    assertEquals("Hello", poster(id).get("footer_note"));
    assertEquals(List.of("Hello", "New"), lines(id));
    helloIsIntact();
  }

  @Test
  void updateDoesNotOverwriteTheStoredPhrase() throws Exception {
    var id = send(post("/posters"), "{\"title\": {\"text\": \"Hello\"}}").get("id").asLong();

    send(put("/posters/{id}", id), """
        {"title": {"text": "Hello"}, "comment": {"text": "Later"}, "lines": [{"phrase": {"text": "Hello"}}]}""");

    assertEquals("Later", poster(id).get("comment"));
    assertEquals(List.of("Hello"), lines(id));
    helloIsIntact();
  }

  @Test
  void patchTakesStoredAndNewPhrases() throws Exception {
    var id = send(post("/posters"), "{\"code\": \"P\"}").get("id").asLong();

    send(patch("/posters/{id}", id), """
        {"title": {"text": "Brand new"}, "comment": {"text": "Hello"}, "lines": [{"phrase": {"text": "Hello"}}]}""");

    assertEquals("Brand new", poster(id).get("title"));
    assertEquals("Hello", poster(id).get("comment"));
    assertEquals(List.of("Hello"), lines(id));
    helloIsIntact();
  }

  @Test
  void aQueryInTheResolverDoesNotFlushTheUnfinishedEntity() throws Exception {
    var id = send(post("/posters"), "{\"code\": \"P\"}").get("id").asLong();

    send(patch("/posters/{id}", id), """
        {"code": "Q", "title": {"text": "Other"}, "comment": {"estonian": "Tere"}}""");

    assertEquals("Hello", poster(id).get("comment"));
    assertEquals("Other", poster(id).get("title"));
    assertEquals("Q", poster(id).get("code"));
  }

  @Test
  void whatResolvesToNothingClearsTheField() throws Exception {
    var id = send(post("/posters"), "{\"title\": {\"text\": \"Hello\"}}").get("id").asLong();

    send(patch("/posters/{id}", id), "{\"title\": {}}");

    assertNull(poster(id).get("title"));
  }

  @Test
  void aChildAddedOnItsOwnAndADirectSaveAreCovered() throws Exception {
    var saved = repository.save(Poster.builder().title(Phrase.builder().text("Hello").build()).build());
    send(post("/posters/{id}/lines", saved.getId()), "{\"phrase\": {\"text\": \"Hello\"}}");

    assertEquals("Hello", poster(saved.getId()).get("title"));
    assertEquals(List.of("Hello"), lines(saved.getId()));
    helloIsIntact();
  }

  @Test
  void thePhraseItselfCanStillBeEdited() throws Exception {
    send(put("/phrases/{id}", "Hello"), "{\"text\": \"Hello\", \"estonian\": \"Tervist\"}");

    assertEquals("Tervist", jdbcTemplate.queryForObject("SELECT estonian FROM phrases WHERE text = 'Hello'", String.class));
  }
}
