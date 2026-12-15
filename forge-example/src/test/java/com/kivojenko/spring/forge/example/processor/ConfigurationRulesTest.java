package com.kivojenko.spring.forge.example.processor;

import static com.google.testing.compile.CompilationSubject.assertThat;
import static com.google.testing.compile.Compiler.javac;
import static org.assertj.core.api.Assertions.assertThat;

import com.google.testing.compile.Compilation;
import com.google.testing.compile.JavaFileObjects;
import com.kivojenko.spring.forge.processor.ForgeProcessor;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import javax.tools.JavaFileObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Packages and repository interfaces given once in {@code springforge.yml} instead of on every entity. */
class ConfigurationRulesTest {

  private static final String PACKAGES = """
      repository:
        package: shop.repository
      packages:
        from: shop.model
        map:
          organism: species
          product: product
          product.size: product.measure
      """;

  private static final String INTERFACES = """
      repository:
        interfaces:
          shop.Coded: shop.WithCode
          shop.Labelled: [shop.WithLabel, shop.Marker]
      """;

  private static final List<JavaFileObject> CONTRACTS = List.of(
      source("shop.Coded", "public interface Coded { String getCode(); }"),
      source("shop.Labelled", "public interface Labelled { String getLabel(); }"),
      source("shop.Marker", "public interface Marker {}"),
      source("shop.WithCode", "public interface WithCode<T> { java.util.Optional<T> findByCode(String code); }"),
      source("shop.WithLabel", "public interface WithLabel<T> { java.util.List<T> findByLabel(String label); }"),
      source("shop.Base", """
          @jakarta.persistence.MappedSuperclass
          public abstract class Base implements Coded {
            protected String code;
            public String getCode() { return code; }
          }
          """)
  );

  @TempDir
  private Path directory;

  private static JavaFileObject source(String name, String body) {
    return JavaFileObjects.forSourceString(name, "package " + name.substring(0, name.lastIndexOf('.')) + ";\n" + body);
  }

  private static JavaFileObject entity(String name, String annotation, String inheritance) {
    return source(name, """
        import com.kivojenko.spring.forge.annotation.*;
        import jakarta.persistence.*;

        @Entity
        %s
        public class %s %s {
          @Id private Long id;
          private String label;
          public Long getId() { return id; }
          public void setId(Long id) { this.id = id; }
          public String getLabel() { return label; }
        }
        """.formatted(annotation, name.substring(name.lastIndexOf('.') + 1), inheritance));
  }

  private Compilation compile(String yaml, JavaFileObject... sources) throws IOException {
    var config = Files.writeString(directory.resolve("springforge.yml"), yaml);
    var all = new java.util.ArrayList<>(CONTRACTS);
    all.addAll(List.of(sources));
    return javac()
        .withProcessors(new ForgeProcessor())
        .withOptions("-Aspringforge.config=" + config)
        .compile(all);
  }

  private String repositoryPackage(String entity, String annotation) throws IOException {
    var compilation = compile(PACKAGES, entity(entity, annotation, ""));
    assertThat(compilation).succeeded();
    var name = compilation.generatedSourceFiles().getFirst().getName().replaceFirst("^/?SOURCE_OUTPUT/", "");
    return name.substring(0, name.lastIndexOf('/')).replace('/', '.');
  }

  private static String declaration(Compilation compilation, String repository) throws IOException {
    var content = compilation.generatedSourceFile(repository).orElseThrow().getCharContent(true).toString();
    return content.substring(content.indexOf("public interface"), content.indexOf('{'));
  }

  @Test
  void followsThePackageOfTheEntity() throws IOException {
    assertThat(repositoryPackage("shop.model.brand.Brand", "@WithJpaRepository")).isEqualTo("shop.repository.brand");
    assertThat(repositoryPackage("shop.model.brand.logo.Logo", "@WithJpaRepository"))
        .isEqualTo("shop.repository.brand.logo");
  }

  @Test
  void mapsAPackageWithEverythingBelowIt() throws IOException {
    assertThat(repositoryPackage("shop.model.organism.Organ", "@WithJpaRepository")).isEqualTo("shop.repository.species");
    assertThat(repositoryPackage("shop.model.organism.taxon.Taxon", "@WithJpaRepository"))
        .isEqualTo("shop.repository.species");
  }

  @Test
  void prefersTheLongestMapping() throws IOException {
    assertThat(repositoryPackage("shop.model.product.media.Image", "@WithJpaRepository"))
        .isEqualTo("shop.repository.product");
    assertThat(repositoryPackage("shop.model.product.size.Volume", "@WithJpaRepository"))
        .isEqualTo("shop.repository.product.measure");
  }

  @Test
  void doesNotMistakeACommonPrefixForAPackage() throws IOException {
    assertThat(repositoryPackage("shop.model.organisms.Herd", "@WithJpaRepository"))
        .isEqualTo("shop.repository.organisms");
    assertThat(repositoryPackage("shop.modelling.Draft", "@WithJpaRepository")).isEqualTo("shop.repository");
  }

  @Test
  void addsNoSubPackageAtTheRootOrOutsideIt() throws IOException {
    assertThat(repositoryPackage("shop.model.Word", "@WithJpaRepository")).isEqualTo("shop.repository");
    assertThat(repositoryPackage("other.Thing", "@WithJpaRepository")).isEqualTo("shop.repository");
  }

  @Test
  void explicitPackageNameWins() throws IOException {
    assertThat(repositoryPackage("shop.model.organism.Organ", "@WithJpaRepository(packageName = \"anatomy\")"))
        .isEqualTo("shop.repository.anatomy");
  }

  @Test
  void addsInterfacesToRepositoriesOfMatchingEntities() throws IOException {
    var compilation = compile(
        INTERFACES,
        entity("shop.Country", "@WithJpaRepository", "extends Base"),
        entity("shop.Tag", "@WithService", "implements Labelled"),
        entity("shop.Note", "@WithJpaRepository", "")
    );

    assertThat(compilation).succeeded();
    assertThat(declaration(compilation, "shop.CountryForgeRepository"))
        .contains("JpaRepository<Country, Long>, WithCode<Country>").doesNotContain("WithLabel");
    assertThat(declaration(compilation, "shop.TagForgeRepository")).contains("WithLabel<Tag>, Marker");
    assertThat(declaration(compilation, "shop.NoteForgeRepository")).doesNotContain("With");
  }

  @Test
  void doesNotRepeatAnInterfaceTheAnnotationAlreadyNames() throws IOException {
    var compilation = compile(
        INTERFACES,
        entity("shop.Country", "@WithJpaRepository(interfaces = {WithCode.class, Marker.class})", "extends Base")
    );

    assertThat(compilation).succeeded();
    assertThat(declaration(compilation, "shop.CountryForgeRepository"))
        .containsOnlyOnce("WithCode<Country>").contains("Marker");
  }

  @Test
  void reportsAnUnknownTypeInARule() throws IOException {
    var compilation = compile("""
        repository:
          interfaces:
            shop.Coded: shop.WithCoed
        """, entity("shop.Country", "@WithJpaRepository", "extends Base"));

    assertThat(compilation).failed();
    assertThat(compilation).hadErrorContaining("repository.interfaces in springforge.yml: shop.WithCoed is not on the classpath");
  }

  @Test
  void reportsAMissingConfigurationFile() {
    var compilation = javac()
        .withProcessors(new ForgeProcessor())
        .withOptions("-Aspringforge.config=" + directory.resolve("absent.yml"))
        .compile(entity("shop.Note", "@WithJpaRepository", ""));

    assertThat(compilation).failed();
    assertThat(compilation).hadErrorContaining("absent.yml");
  }
}
