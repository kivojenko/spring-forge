package com.kivojenko.spring.forge.example.controller;

import com.kivojenko.spring.forge.example.WithPostgres;
import com.kivojenko.spring.forge.example.model.filter.Country;
import com.kivojenko.spring.forge.example.model.filter.CountryForgeRepository;
import com.kivojenko.spring.forge.example.model.filter.Office;
import com.kivojenko.spring.forge.example.model.filter.OfficeForgeRepository;
import com.kivojenko.spring.forge.example.model.filter.Product;
import com.kivojenko.spring.forge.example.model.filter.ProductCategory;
import com.kivojenko.spring.forge.example.model.filter.ProductCategoryForgeRepository;
import com.kivojenko.spring.forge.example.model.filter.ProductForgeRepository;
import com.kivojenko.spring.forge.example.model.filter.Tag;
import com.kivojenko.spring.forge.example.model.filter.TagForgeRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * PATCH resolves entity associations given by id to the stored rows instead of storing detached copies.
 */
@SpringBootTest
public class PatchAssociationReferenceTest extends WithPostgres {

  @Autowired
  private ProductForgeRepository productRepository;
  @Autowired
  private ProductCategoryForgeRepository categoryRepository;
  @Autowired
  private TagForgeRepository tagRepository;
  @Autowired
  private OfficeForgeRepository officeRepository;
  @Autowired
  private CountryForgeRepository countryRepository;
  @Autowired
  private TransactionTemplate transactionTemplate;

  @AfterEach
  void tearDown() {
    productRepository.deleteAll();
    categoryRepository.deleteAll();
    tagRepository.deleteAll();
    officeRepository.deleteAll();
    countryRepository.deleteAll();
  }

  private void patchJson(String path, Object id, Object body) throws Exception {
    mockMvc.perform(patch(path, id).contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(body)))
        .andExpect(status().isOk());
  }

  @Test
  void setsManyToOneByIdAndReturnsTheStoredEntity() throws Exception {
    var category = categoryRepository.save(ProductCategory.builder().name("PatchRefCategory").build());
    var product = productRepository.save(Product.builder().name("PatchRefProduct").sku("PATCH_REF_1").build());

    mockMvc.perform(patch("/products/{id}", product.getId())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"category\": {\"id\": " + category.getId() + "}}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.category.id", is(category.getId().intValue())))
        .andExpect(jsonPath("$.category.name", is("PatchRefCategory")))
        .andExpect(jsonPath("$.name", is("PatchRefProduct")));

    assertEquals(category.getId(), categoryIdOf(product.getId()));
    assertEquals("PatchRefCategory", categoryRepository.findById(category.getId()).orElseThrow().getName());
  }

  @Test
  void otherPropertiesNextToTheIdDoNotChangeTheReferencedRow() throws Exception {
    var category = categoryRepository.save(ProductCategory.builder().name("PatchRefKeep").build());
    var product = productRepository.save(Product.builder().name("PatchRefProduct").sku("PATCH_REF_2").build());

    mockMvc.perform(patch("/products/{id}", product.getId())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"category\": {\"id\": " + category.getId() + ", \"name\": \"Overwritten\"}}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.category.name", is("PatchRefKeep")));

    assertEquals("PatchRefKeep", categoryRepository.findById(category.getId()).orElseThrow().getName());
  }

  @Test
  void nullClearsAManyToOne() throws Exception {
    var category = categoryRepository.save(ProductCategory.builder().name("PatchRefClear").build());
    var product = productRepository.save(
        Product.builder().name("PatchRefProduct").sku("PATCH_REF_3").category(category).build());

    var body = new java.util.HashMap<String, Object>();
    body.put("category", null);
    mockMvc.perform(patch("/products/{id}", product.getId())
            .contentType(MediaType.APPLICATION_JSON)
            .content(objectMapper.writeValueAsString(body)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.category", nullValue()));

    assertNull(categoryIdOf(product.getId()));
  }

  @Test
  void absentManyToOneIsLeftAlone() throws Exception {
    var category = categoryRepository.save(ProductCategory.builder().name("PatchRefKeepSet").build());
    var product = productRepository.save(
        Product.builder().name("PatchRefProduct").sku("PATCH_REF_4").category(category).build());

    mockMvc.perform(patch("/products/{id}", product.getId())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"name\": \"Renamed\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.name", is("Renamed")))
        .andExpect(jsonPath("$.category.name", is("PatchRefKeepSet")));

    assertEquals(category.getId(), categoryIdOf(product.getId()));
  }

  @Test
  void replacesManyToManyByIds() throws Exception {
    var old = tagRepository.save(Tag.builder().name("PatchRefOld").build());
    var a = tagRepository.save(Tag.builder().name("PatchRefA").build());
    var b = tagRepository.save(Tag.builder().name("PatchRefB").build());
    var product = productRepository.save(Product.builder()
        .name("PatchRefProduct")
        .sku("PATCH_REF_5")
        .tags(new HashSet<>(Set.of(old)))
        .build());

    patchJson("/products/{id}", product.getId(),
        Map.of("tags", List.of(Map.of("id", a.getId()), Map.of("id", b.getId()))));

    mockMvc.perform(patch("/products/{id}", product.getId())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.tags", hasSize(2)))
        .andExpect(jsonPath("$.tags[*].name", containsInAnyOrder("PatchRefA", "PatchRefB")));

    assertEquals(Set.of(a.getId(), b.getId()), tagIdsOf(product.getId()));
    assertEquals(3, tagRepository.count());
  }

  @Test
  void resolvesAStringIdThroughTheMetamodel() throws Exception {
    countryRepository.save(Country.builder().code("PX").name("Patchland").build());
    var office = officeRepository.save(Office.builder().name("Patch Office").build());

    mockMvc.perform(patch("/offices/{id}", office.getId())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"country\": {\"code\": \"PX\"}}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.country.code", is("PX")))
        .andExpect(jsonPath("$.country.name", is("Patchland")));
  }

  @Test
  void putAlreadyLinksAReferenceByIdThroughMerge() throws Exception {
    countryRepository.save(Country.builder().code("PY").name("Putland").build());
    var office = officeRepository.save(Office.builder().name("Put Office").build());

    mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/offices/{id}", office.getId())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"name\": \"Put Office\", \"country\": {\"code\": \"PY\"}}"))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.country.code", is("PY")))
        .andExpect(jsonPath("$.country.name", is("Putland")));

    assertEquals("Putland", countryRepository.findById("PY").orElseThrow().getName());
  }

  @Test
  void unknownIdIsABadRequest() throws Exception {
    var product = productRepository.save(Product.builder().name("PatchRefProduct").sku("PATCH_REF_6").build());

    mockMvc.perform(patch("/products/{id}", product.getId())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"category\": {\"id\": 987654321}}"))
        .andExpect(status().isBadRequest())
        .andExpect(status().reason(containsString("ProductCategory with id 987654321 not found")));

    mockMvc.perform(patch("/products/{id}", product.getId())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"tags\": [{\"id\": 987654321}]}"))
        .andExpect(status().isBadRequest())
        .andExpect(status().reason(containsString("Tag with id 987654321 not found")));

    mockMvc.perform(patch("/offices/{id}", officeRepository.save(Office.builder().name("O").build()).getId())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"country\": {\"code\": \"ZZ\"}}"))
        .andExpect(status().isBadRequest())
        .andExpect(status().reason(containsString("Country with code ZZ not found")));
  }

  private Long categoryIdOf(Long productId) {
    return transactionTemplate.execute(s -> {
      var category = productRepository.findById(productId).orElseThrow().getCategory();
      return category == null ? null : category.getId();
    });
  }

  private Set<Long> tagIdsOf(Long productId) {
    return transactionTemplate.execute(s -> productRepository.findById(productId).orElseThrow()
        .getTags().stream().map(Tag::getId).collect(Collectors.toSet()));
  }
}
