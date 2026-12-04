package com.kivojenko.spring.forge.example.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.head;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kivojenko.spring.forge.example.WithPostgres;
import com.kivojenko.spring.forge.example.model.readonly.Galaxy;
import com.kivojenko.spring.forge.example.model.readonly.GalaxyForgeRepository;
import com.kivojenko.spring.forge.example.model.readonly.Planet;
import com.kivojenko.spring.forge.example.model.readonly.PlanetForgeController;
import com.kivojenko.spring.forge.example.model.readonly.PlanetForgeRepository;
import com.kivojenko.spring.forge.example.model.readonly.PlanetForgeService;
import com.kivojenko.spring.forge.example.model.readonly.PlanetTag;
import com.kivojenko.spring.forge.example.model.readonly.PlanetTagForgeRepository;
import com.kivojenko.spring.forge.jpa.contract.ForgeAbstractController;
import com.kivojenko.spring.forge.jpa.contract.ForgeReadOnlyController;
import java.util.EnumSet;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.RequestBuilder;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

/**
 * Integration tests for {@code @WithRestController(readOnly = true)} ({@link Planet}): the read endpoints work,
 * while no create, update, patch, delete, get-or-create or write association endpoint exists. The generated
 * service still writes, which is how the data is seeded here.
 */
@SpringBootTest
public class ReadOnlyControllerTest extends WithPostgres {

  @Autowired
  private PlanetForgeService planetService;
  @Autowired
  private PlanetForgeRepository planetRepository;
  @Autowired
  private GalaxyForgeRepository galaxyRepository;
  @Autowired
  private PlanetTagForgeRepository planetTagRepository;
  @Autowired
  @Qualifier("requestMappingHandlerMapping")
  private RequestMappingHandlerMapping handlerMapping;

  private long earthId;
  private long milkyWayId;
  private long rockyId;

  @BeforeEach
  void setUp() {
    clean();
    milkyWayId = galaxyRepository.save(Galaxy.builder().name("Milky Way").build()).getId();
    rockyId = planetTagRepository.save(PlanetTag.builder().name("Rocky").build()).getId();

    earthId = planetService.create(Planet.builder().name("Earth").build()).getId();
    planetService.create(Planet.builder().name("Mars").build());
    planetService.addExistingGalaxy(earthId, milkyWayId);
    planetService.addExistingTags(earthId, rockyId);
  }

  @AfterEach
  void tearDown() {
    clean();
  }

  private void clean() {
    planetRepository.deleteAll();
    galaxyRepository.deleteAll();
    planetTagRepository.deleteAll();
  }

  @Test
  void controllerExtendsTheReadOnlyBase() {
    assertThat(ForgeReadOnlyController.class).isAssignableFrom(PlanetForgeController.class);
    assertThat(ForgeAbstractController.class.isAssignableFrom(PlanetForgeController.class)).isFalse();
  }

  @Test
  void readEndpointsWork() throws Exception {
    mockMvc.perform(get("/planets"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content", hasSize(2)));

    mockMvc.perform(get("/planets/count"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$", is(2)));

    mockMvc.perform(get("/planets/{id}", earthId))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.name", is("Earth")));

    mockMvc.perform(head("/planets/{id}", earthId)).andExpect(status().isOk());

    mockMvc.perform(get("/planets/{id}/galaxy", earthId))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.name", is("Milky Way")));

    mockMvc.perform(get("/planets/{id}/tags", earthId))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$", hasSize(1)))
        .andExpect(jsonPath("$[0].name", is("Rocky")));
  }

  @Test
  void writeRoutesAreAbsent() throws Exception {
    var json = MediaType.APPLICATION_JSON;
    var body = "{\"name\":\"Venus\"}";

    expectNoRoute(post("/planets").contentType(json).content(body));
    expectNoRoute(put("/planets/{id}", earthId).contentType(json).content(body));
    expectNoRoute(patch("/planets/{id}", earthId).contentType(json).content(body));
    expectNoRoute(delete("/planets/{id}", earthId));
    expectNoRoute(post("/planets/get-or-create").param("name", "Venus"));

    // many-to-one: addNew, linkExisting, remove
    expectNoRoute(post("/planets/{id}/galaxy", earthId).contentType(json).content(body));
    expectNoRoute(put("/planets/{id}/galaxy/{galaxyId}", earthId, milkyWayId));
    expectNoRoute(delete("/planets/{id}/galaxy/{galaxyId}", earthId, milkyWayId));

    // many-to-many: addNew, linkExisting, remove
    expectNoRoute(post("/planets/{id}/tags", earthId).contentType(json).content(body));
    expectNoRoute(put("/planets/{id}/tags/{planetTagId}", earthId, rockyId));
    expectNoRoute(delete("/planets/{id}/tags/{planetTagId}", earthId, rockyId));

    // nothing was written
    assertThat(planetRepository.count()).isEqualTo(2);
    mockMvc.perform(get("/planets/{id}/galaxy", earthId)).andExpect(jsonPath("$.name", is("Milky Way")));
    mockMvc.perform(get("/planets/{id}/tags", earthId)).andExpect(jsonPath("$", hasSize(1)));
  }

  @Test
  void onlyGetAndHeadMappingsAreRegistered() {
    var allowed = EnumSet.of(RequestMethod.GET, RequestMethod.HEAD);
    var planetMappings = handlerMapping.getHandlerMethods().entrySet().stream()
        .filter(e -> e.getValue().getBeanType() == PlanetForgeController.class)
        .toList();

    assertThat(planetMappings).isNotEmpty();
    for (var entry : planetMappings) {
      RequestMappingInfo info = entry.getKey();
      HandlerMethod method = entry.getValue();
      Set<RequestMethod> methods = info.getMethodsCondition().getMethods();
      assertThat(methods).as(method.getMethod().getName()).isNotEmpty();
      assertThat(allowed).as(method.getMethod().getName()).containsAll(methods);
    }
  }

  @Test
  void writableNeighbourControllersKeepTheirWriteEndpoints() throws Exception {
    mockMvc.perform(post("/galaxies")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"name\":\"Andromeda\"}"))
        .andExpect(status().isCreated());
  }

  private void expectNoRoute(RequestBuilder request) throws Exception {
    var code = mockMvc.perform(request).andReturn().getResponse().getStatus();
    assertThat(code).as("status of a write route on a read-only controller").isIn(404, 405);
  }
}
