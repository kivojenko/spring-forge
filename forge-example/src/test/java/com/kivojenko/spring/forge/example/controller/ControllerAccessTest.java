package com.kivojenko.spring.forge.example.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.head;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kivojenko.spring.forge.example.WithPostgres;
import com.kivojenko.spring.forge.example.model.secured.Announcement;
import com.kivojenko.spring.forge.example.model.secured.AnnouncementForgeRepository;
import com.kivojenko.spring.forge.example.model.secured.AnnouncementTopic;
import com.kivojenko.spring.forge.example.model.secured.AnnouncementTopicForgeRepository;
import com.kivojenko.spring.forge.example.model.secured.AuditEntry;
import com.kivojenko.spring.forge.example.model.secured.AuditEntryForgeRepository;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Integration tests for the {@code access}, {@code readAccess} and {@code writeAccess} attributes of
 * {@code @WithRestController}, generated as {@code @PreAuthorize} on the controller methods:
 * {@link Announcement} is public-read / admin-write, {@link AuditEntry} is read-only and restricted to
 * ADMIN or AUDITOR, and {@link AnnouncementTopic} has no rules and stays open.
 */
@SpringBootTest
public class ControllerAccessTest extends WithPostgres {

  private static final MediaType JSON = MediaType.APPLICATION_JSON;

  @Autowired
  private AnnouncementForgeRepository announcementRepository;
  @Autowired
  private AnnouncementTopicForgeRepository topicRepository;
  @Autowired
  private AuditEntryForgeRepository auditEntryRepository;

  private long announcementId;
  private long topicId;
  private long auditEntryId;

  @BeforeEach
  void setUp() {
    clean();
    var topic = topicRepository.save(AnnouncementTopic.builder().name("Releases").build());
    topicId = topic.getId();
    announcementId = announcementRepository.save(Announcement.builder().name("v1 is out").topic(topic).build()).getId();
    auditEntryId = auditEntryRepository.save(AuditEntry.builder().message("admin logged in").build()).getId();
  }

  @AfterEach
  void tearDown() {
    clean();
  }

  private void clean() {
    announcementRepository.deleteAll();
    topicRepository.deleteAll();
    auditEntryRepository.deleteAll();
  }

  // --- public read / admin write -------------------------------------------------------------

  @Test
  void anonymousCanReadAnnouncements() throws Exception {
    mockMvc.perform(get("/announcements")).andExpect(status().isOk()).andExpect(jsonPath("$.content", hasSize(1)));
    mockMvc.perform(get("/announcements/count")).andExpect(status().isOk()).andExpect(jsonPath("$", is(1)));
    mockMvc.perform(get("/announcements/{id}", announcementId)).andExpect(status().isOk());
    mockMvc.perform(head("/announcements/{id}", announcementId)).andExpect(status().isOk());
    mockMvc.perform(get("/announcements/{id}/topic", announcementId))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.name", is("Releases")));
  }

  @Test
  void anonymousCannotWriteAnnouncements() throws Exception {
    for (var request : announcementWrites()) {
      expectDenied(request);
    }
    assertNothingWritten();
  }

  @Test
  @WithMockUser(roles = "USER")
  void userWithoutAdminRoleCannotWriteAnnouncements() throws Exception {
    mockMvc.perform(get("/announcements/{id}", announcementId)).andExpect(status().isOk());
    for (var request : announcementWrites()) {
      assertThat(mockMvc.perform(request).andReturn().getResponse().getStatus())
          .as(request.toString())
          .isEqualTo(403);
    }
    assertNothingWritten();
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void adminCanWriteAnnouncements() throws Exception {
    mockMvc.perform(post("/announcements").contentType(JSON).content("{\"name\":\"v2 is out\"}"))
        .andExpect(status().isCreated());
    mockMvc.perform(post("/announcements/get-or-create").param("name", "v3 is out"))
        .andExpect(status().isOk());
    mockMvc.perform(patch("/announcements/{id}", announcementId).contentType(JSON).content("{\"name\":\"v1.0 is out\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.name", is("v1.0 is out")));
    mockMvc.perform(delete("/announcements/{id}/topic/{topicId}", announcementId, topicId))
        .andExpect(status().is2xxSuccessful());
    mockMvc.perform(put("/announcements/{id}/topic/{topicId}", announcementId, topicId))
        .andExpect(status().is2xxSuccessful());
    mockMvc.perform(post("/announcements/{id}/topic", announcementId).contentType(JSON).content("{\"name\":\"News\"}"))
        .andExpect(status().isCreated());

    assertThat(announcementRepository.count()).isEqualTo(3);
  }

  private List<MockHttpServletRequestBuilder> announcementWrites() {
    var body = "{\"name\":\"hacked\"}";
    return List.of(
        post("/announcements").contentType(JSON).content(body),
        put("/announcements/{id}", announcementId).contentType(JSON).content(body),
        patch("/announcements/{id}", announcementId).contentType(JSON).content(body),
        delete("/announcements/{id}", announcementId),
        post("/announcements/get-or-create").param("name", "hacked"),
        post("/announcements/{id}/topic", announcementId).contentType(JSON).content(body),
        put("/announcements/{id}/topic/{topicId}", announcementId, topicId),
        delete("/announcements/{id}/topic/{topicId}", announcementId, topicId)
    );
  }

  private void assertNothingWritten() throws Exception {
    assertThat(announcementRepository.count()).isEqualTo(1);
    assertThat(topicRepository.count()).isEqualTo(1);
    mockMvc.perform(get("/announcements/{id}", announcementId)).andExpect(jsonPath("$.name", is("v1 is out")));
    mockMvc.perform(get("/announcements/{id}/topic", announcementId)).andExpect(jsonPath("$.name", is("Releases")));
  }

  // --- restricted and read-only -----------------------------------------------------------------

  @Test
  void anonymousCannotReadAuditEntries() throws Exception {
    expectDenied(get("/auditEntries"));
    expectDenied(get("/auditEntries/count"));
    expectDenied(get("/auditEntries/{id}", auditEntryId));
  }

  @Test
  void userWithoutRoleCannotReadAuditEntries() throws Exception {
    mockMvc.perform(get("/auditEntries").with(user("bob").roles("USER"))).andExpect(status().isForbidden());
    mockMvc.perform(get("/auditEntries/{id}", auditEntryId).with(user("bob").roles("USER")))
        .andExpect(status().isForbidden());
  }

  @Test
  void auditorAndAdminCanReadAuditEntries() throws Exception {
    for (var role : List.of("AUDITOR", "ADMIN")) {
      mockMvc.perform(get("/auditEntries").with(user("u").roles(role)))
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.content", hasSize(1)));
      mockMvc.perform(get("/auditEntries/{id}", auditEntryId).with(user("u").roles(role)))
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.message", is("admin logged in")));
    }
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void readOnlyControllerHasNoWriteRoutesEvenForAdmin() throws Exception {
    assertThat(mockMvc.perform(post("/auditEntries").contentType(JSON).content("{\"message\":\"x\"}"))
        .andReturn().getResponse().getStatus()).isIn(404, 405);
    assertThat(mockMvc.perform(delete("/auditEntries/{id}", auditEntryId))
        .andReturn().getResponse().getStatus()).isIn(404, 405);
    assertThat(auditEntryRepository.count()).isEqualTo(1);
  }

  // --- controllers without rules stay open ----------------------------------------------------

  @Test
  void controllerWithoutAccessRulesStaysOpen() throws Exception {
    mockMvc.perform(post("/announcementTopics").contentType(JSON).content("{\"name\":\"Security\"}"))
        .andExpect(status().isCreated());
    mockMvc.perform(get("/announcementTopics")).andExpect(status().isOk());
  }

  private void expectDenied(MockHttpServletRequestBuilder request) throws Exception {
    assertThat(mockMvc.perform(request).andReturn().getResponse().getStatus())
        .as(request.toString())
        .isIn(401, 403);
  }
}
