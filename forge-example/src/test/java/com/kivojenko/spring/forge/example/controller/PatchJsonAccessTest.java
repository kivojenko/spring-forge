package com.kivojenko.spring.forge.example.controller;

import com.kivojenko.spring.forge.example.WithPostgres;
import com.kivojenko.spring.forge.example.model.patch.GuardedNote;
import com.kivojenko.spring.forge.example.model.patch.GuardedNoteForgeRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;

import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * PATCH only sets properties a POST/PUT body could set: Jackson's ignore and read-only markers are respected.
 */
@SpringBootTest
public class PatchJsonAccessTest extends WithPostgres {

  @Autowired
  private GuardedNoteForgeRepository repository;

  @AfterEach
  void tearDown() {
    repository.deleteAll();
  }

  private GuardedNote saved() {
    return repository.save(GuardedNote.builder()
        .text("original")
        .secret("s3cret")
        .createdBy("alice")
        .approvedBy("bob")
        .build());
  }

  @Test
  void skipsIgnoredReadOnlyAndClassIgnoredPropertiesButAppliesTheRest() throws Exception {
    var note = saved();

    mockMvc.perform(patch("/guardedNotes/{id}", note.getId())
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                {"text": "changed", "secret": "hacked", "createdBy": "mallory", "approvedBy": "mallory"}
                """))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.text", is("changed")))
        .andExpect(jsonPath("$.createdBy", is("alice")))
        .andExpect(jsonPath("$.approvedBy", is("bob")));

    var stored = repository.findById(note.getId()).orElseThrow();
    assertEquals("changed", stored.getText());
    assertEquals("s3cret", stored.getSecret());
    assertEquals("alice", stored.getCreatedBy());
    assertEquals("bob", stored.getApprovedBy());
  }

  @Test
  void nullCannotClearAProtectedProperty() throws Exception {
    var note = saved();

    mockMvc.perform(patch("/guardedNotes/{id}", note.getId())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"secret\": null, \"createdBy\": null}"))
        .andExpect(status().isOk());

    var stored = repository.findById(note.getId()).orElseThrow();
    assertEquals("s3cret", stored.getSecret());
    assertEquals("alice", stored.getCreatedBy());
  }
}
