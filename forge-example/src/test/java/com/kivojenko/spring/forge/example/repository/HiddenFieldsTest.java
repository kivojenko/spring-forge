package com.kivojenko.spring.forge.example.repository;

import com.kivojenko.spring.forge.example.WithPostgres;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** A {@code PUT} keeps what the API never showed its sender. */
@SpringBootTest
public class HiddenFieldsTest extends WithPostgres {
  private Long ann;
  private Long bob;
  private Long parcel;

  @BeforeEach
  void seed() {
    ann = jdbcTemplate.queryForObject("INSERT INTO senders (name) VALUES ('Ann') RETURNING id", Long.class);
    bob = jdbcTemplate.queryForObject("INSERT INTO senders (name) VALUES ('Bob') RETURNING id", Long.class);
    parcel = jdbcTemplate.queryForObject("""
        INSERT INTO parcels (label, e_mail, is_fragile, sender_id, pin, status, attempts, registered_at)
        VALUES ('books', 'a@b.c', true, ?, '1234', 'SENT', 3, '2020-01-01') RETURNING id""", Long.class, ann);
    jdbcTemplate.update("INSERT INTO parcel_notes (parcel_id, notes) VALUES (?, 'ring twice')", parcel);
    jdbcTemplate.update("INSERT INTO parcel_items (parcel_id, name) VALUES (?, 'atlas')", parcel);
  }

  @AfterEach
  void deleteAll() {
    jdbcTemplate.execute("TRUNCATE senders, parcels, parcel_notes, parcel_items CASCADE");
  }

  private Map<String, Object> row() {
    return jdbcTemplate.queryForMap("SELECT * FROM parcels WHERE id = ?", parcel);
  }

  private List<String> notes() {
    return jdbcTemplate.queryForList("SELECT notes FROM parcel_notes WHERE parcel_id = ?", String.class, parcel);
  }

  private List<String> items() {
    return jdbcTemplate.queryForList("SELECT name FROM parcel_items WHERE parcel_id = ?", String.class, parcel);
  }

  private void putParcel(String body) throws Exception {
    mockMvc.perform(put("/parcels/{id}", parcel).contentType(MediaType.APPLICATION_JSON).content(body))
        .andExpect(status().isCreated());
  }

  // Repeated, as a default such as Instant.now() can come out the same twice
  @RepeatedTest(50)
  void sendingBackWhatWasReturnedChangesNothing() throws Exception {
    var before = row();
    var body = mockMvc.perform(get("/parcels/{id}", parcel)).andReturn().getResponse().getContentAsString();
    assertThat(body).doesNotContain("sender", "pin", "notes", "items", "attempts", "registeredAt").contains("SENT");
    putParcel(body);

    assertThat(row()).isEqualTo(before);
    assertThat(notes()).containsExactly("ring twice");
    assertThat(items()).containsExactly("atlas");
  }

  @Test
  void writeOnlyFieldsCanStillBeSet() throws Exception {
    putParcel("""
        {"label": "x", "sender": {"id": %d}, "pin": "9", "notes": ["leave it"], "items": [{"name": "map"}]}""".formatted(bob));

    assertThat(row()).containsEntry("sender_id", bob).containsEntry("pin", "9");
    assertThat(notes()).containsExactly("leave it");
    assertThat(items()).containsExactly("map");
  }

  @Test
  void whatTheApiReturnsIsStillCleared() throws Exception {
    putParcel("{\"status\": \"LOST\", \"attempts\": 9}");

    assertThat(row()).containsEntry("label", null).containsEntry("e_mail", null).containsEntry("is_fragile", false)
        .containsEntry("status", "SENT").containsEntry("attempts", 3);
  }

  @Test
  void patchClearsWriteOnlyFields() throws Exception {
    mockMvc.perform(patch("/parcels/{id}", parcel).contentType(MediaType.APPLICATION_JSON)
        .content("{\"pin\": null, \"notes\": []}")).andExpect(status().isOk());

    assertThat(row()).containsEntry("pin", null).containsEntry("label", "books");
    assertThat(notes()).isEmpty();
  }

  @Test
  void hiddenChildrenAreNotDeleted() throws Exception {
    mockMvc.perform(put("/senders/{id}", ann).contentType(MediaType.APPLICATION_JSON).content("{\"name\": \"Anna\"}"))
        .andExpect(status().isCreated());

    assertThat(jdbcTemplate.queryForObject("SELECT name FROM senders WHERE id = ?", String.class, ann)).isEqualTo("Anna");
    assertThat(row()).containsEntry("sender_id", ann);
    assertThat(items()).containsExactly("atlas");
  }
}
