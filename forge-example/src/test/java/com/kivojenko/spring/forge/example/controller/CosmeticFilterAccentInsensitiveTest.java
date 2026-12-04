package com.kivojenko.spring.forge.example.controller;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kivojenko.spring.forge.example.WithPostgres;
import com.kivojenko.spring.forge.example.model.filter.CosmeticForgeRepository;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;

/**
 * Integration tests for {@code accentInsensitive = true} on {@code @FilterField} and {@code @FilterSearchField}:
 * an unaccented query finds accented values and an accented query finds unaccented ones, in every kind of
 * string filter, while filters without the flag keep matching accents exactly.
 */
@SpringBootTest
@AutoConfigureMockMvc
public class CosmeticFilterAccentInsensitiveTest extends WithPostgres {

  @Autowired
  private CosmeticForgeRepository cosmeticRepository;

  @BeforeEach
  void setUp() throws Exception {
    cosmeticRepository.deleteAll();

    create("MÁDARA", "Organic Skin", "Latvija", List.of("Mādara Cosmetics"));
    create("Madara", "Plain", "Estonia", List.of());
    create("Bioré", "UV Aqua Rich", "Japan", List.of("Biore"));
    create("Weleda", "Crème Skin Food", "Schweiz", List.of("Éclat"));
  }

  @AfterEach
  void tearDown() {
    cosmeticRepository.deleteAll();
  }

  private void create(String brand, String line, String origin, List<String> aliases) throws Exception {
    var body = objectMapper.writeValueAsString(
        Map.of("brand", brand, "line", line, "origin", origin, "aliases", aliases));
    mockMvc.perform(post("/cosmetics").contentType(MediaType.APPLICATION_JSON).content(body))
        .andExpect(status().isCreated());
  }

  private void expectBrands(String query, String... brands) throws Exception {
    mockMvc.perform(get("/cosmetics" + query))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content", hasSize(brands.length)))
        .andExpect(jsonPath("$.content[*].brand", containsInAnyOrder((Object[]) brands)));
  }

  @Test
  void anUnaccentedQueryFindsAccentedValues() throws Exception {
    expectBrands("?brand=madara", "MÁDARA", "Madara");
    expectBrands("?brand=biore", "Bioré");
  }

  @Test
  void anAccentedQueryFindsUnaccentedValues() throws Exception {
    expectBrands("?brand=mádara", "MÁDARA", "Madara");
    expectBrands("?brand=MÄDÂRÀ", "MÁDARA", "Madara");
  }

  @Test
  void accentInsensitiveMatchStaysCaseSensitiveWithoutIgnoreCase() throws Exception {
    expectBrands("?brandExact=Madara", "Madara");
    expectBrands("?brandExact=Mádara", "Madara");
    expectBrands("?brandExact=MADARA", "MÁDARA");
    expectBrands("?brandExact=madara");
  }

  @Test
  void multiValueFilterIgnoresAccentsOnEveryValue() throws Exception {
    expectBrands("?brands=madara&brands=BIORE", "MÁDARA", "Madara", "Bioré");
  }

  @Test
  void sharedNameFilterIgnoresAccentsOnEveryTarget() throws Exception {
    expectBrands("?label=creme", "Weleda");
    expectBrands("?label=biorè", "Bioré");
  }

  @Test
  void elementCollectionFilterIgnoresAccents() throws Exception {
    expectBrands("?aliases=madara", "MÁDARA");
    expectBrands("?aliases=eclat", "Weleda");
    expectBrands("?aliases=bioré", "Bioré");
  }

  @Test
  void searchIgnoresAccentsOnPlainAndCollectionTargets() throws Exception {
    expectBrands("?search=madara", "MÁDARA", "Madara");
    expectBrands("?search=bioré", "Bioré");
    // Only an alias matches
    expectBrands("?search=ECLAT", "Weleda");
  }

  @Test
  void countHonoursAccentInsensitiveFilters() throws Exception {
    mockMvc.perform(get("/cosmetics/count?brand=madara"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$").value(2));
  }

  @Test
  void filtersWithoutAccentInsensitiveStillMatchAccentsExactly() throws Exception {
    expectBrands("?origin=latvija", "MÁDARA");
    expectBrands("?origin=schweiz", "Weleda");
    expectBrands("?origin=latvíja");
  }
}
