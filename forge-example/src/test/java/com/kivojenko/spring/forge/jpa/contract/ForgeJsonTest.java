package com.kivojenko.spring.forge.jpa.contract;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.annotation.JsonBackReference;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.core.ParameterizedTypeReference;

/** Jackson 2 and Jackson 3 tell Forge the same about a class, so an application may have either. */
class ForgeJsonTest {

  @JsonIgnoreProperties({"ignoredByClass"})
  static class Sample {
    public String name;
    @JsonProperty("label")
    public String title;
    @JsonIgnore
    public String secret;
    @JsonProperty(access = JsonProperty.Access.READ_ONLY)
    public Long count;
    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    public String password;
    @JsonBackReference
    public Sample parent;
    public String ignoredByClass;
    private boolean open;

    public boolean isOpen() {
      return open;
    }

    public void setOpen(boolean open) {
      this.open = open;
    }

    public String getComputed() {
      return "x";
    }
  }

  static List<ForgeJson> both() {
    return List.of(new Jackson2Json(new com.fasterxml.jackson.databind.ObjectMapper()),
        new Jackson3Json(tools.jackson.databind.json.JsonMapper.builder().build()));
  }

  private static Set<String> names(List<ForgeJson.Property> properties) {
    return properties.stream().map(p -> p.name() + "/" + p.internalName()).collect(Collectors.toSet());
  }

  @ParameterizedTest
  @MethodSource("both")
  void writtenAreTheReadablePropertiesNotIgnoredAndNotBackReferences(ForgeJson json) {
    assertThat(names(json.written(Sample.class)))
        .containsExactlyInAnyOrder("name/name", "label/title", "count/count", "open/open", "computed/computed");
  }

  @ParameterizedTest
  @MethodSource("both")
  void acceptedAreTheSettablePropertiesNotIgnoredAndNotReadOnly(ForgeJson json) {
    assertThat(names(json.accepted(Sample.class)))
        .containsExactlyInAnyOrder("name/name", "label/title", "password/password", "parent/parent", "open/open");
  }

  @ParameterizedTest
  @MethodSource("both")
  void convertsIntoGenericTypes(ForgeJson json) {
    var type = new ParameterizedTypeReference<List<Sample>>() {}.getType();
    var converted = (List<?>) json.convert(List.of(Map.of("name", "a", "label", "b")), type);
    assertThat(converted).singleElement().isInstanceOfSatisfying(Sample.class, sample -> {
      assertThat(sample.name).isEqualTo("a");
      assertThat(sample.title).isEqualTo("b");
    });
  }

  @Test
  void prefersJackson2WhenBothArePresent() {
    assertThat(ForgeJson.of(null)).isInstanceOf(Jackson2Json.class);
  }
}
