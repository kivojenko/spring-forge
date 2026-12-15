package com.kivojenko.spring.forge.example.processor;

import static com.google.testing.compile.CompilationSubject.assertThat;
import static com.google.testing.compile.Compiler.javac;
import static org.assertj.core.api.Assertions.assertThat;

import com.google.testing.compile.Compilation;
import com.google.testing.compile.JavaFileObjects;
import com.kivojenko.spring.forge.processor.ForgeProcessor;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import javax.tools.JavaFileObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Entities compiled in one module and used by another, which sees them as class files only. */
class MultiModuleProcessingTest {

  private static final String REPOSITORY_PACKAGE = "-Aspringforge.repository.package=shop.repository";
  private static final String SERVICE_PACKAGE = "-Aspringforge.service.package=shop.service";
  private static final String CONTROLLER_PACKAGE = "-Aspringforge.controller.package=shop.controller";
  private static final String DEFER = "-Aspringforge.controller.generate=false";
  private static final String FROM_DEPENDENCIES = "-Aspringforge.controller.fromDependencies=true";

  private static final JavaFileObject AUTHOR = JavaFileObjects.forSourceString("shop.model.Author", """
      package shop.model;

      import com.kivojenko.spring.forge.annotation.*;
      import com.kivojenko.spring.forge.annotation.endpoint.WithEndpoints;
      import jakarta.persistence.*;
      import java.util.*;

      @Entity
      @WithRestController(path = "writers", writeAccess = "hasRole('ADMIN')")
      @GetOrCreate(fields = "name")
      public class Author {
        @Id @GeneratedValue private Long id;
        private String name;
        @WithEndpoints(read = true, linkExisting = true)
        @OneToMany(mappedBy = "author") private Set<Book> books = new HashSet<>();
        public Long getId() { return id; }
        public void setId(Long id) { this.id = id; }
        public String getName() { return name; }
        public void setName(String name) { this.name = name; }
        public Set<Book> getBooks() { return books; }
      }
      """);

  private static final JavaFileObject BOOK = JavaFileObjects.forSourceString("shop.model.Book", """
      package shop.model;

      import com.kivojenko.spring.forge.annotation.WithJpaRepository;
      import jakarta.persistence.*;

      @Entity
      @WithJpaRepository
      public class Book {
        @Id @GeneratedValue private Long id;
        @ManyToOne private Author author;
        public Long getId() { return id; }
        public void setId(Long id) { this.id = id; }
        public Author getAuthor() { return author; }
        public void setAuthor(Author author) { this.author = author; }
      }
      """);

  /** A module with no Spring Forge annotation of its own. */
  private static final JavaFileObject APPLICATION = JavaFileObjects.forSourceString("shop.api.Application", """
      package shop.api;

      public class Application {}
      """);

  @TempDir
  private Path domainClasses;

  private static Compilation compile(List<File> dependencies, List<String> options, JavaFileObject... sources) {
    var classpath = new ArrayList<>(dependencies);
    Arrays.stream(System.getProperty("java.class.path").split(File.pathSeparator)).map(File::new).forEach(classpath::add);
    return javac()
        .withProcessors(new ForgeProcessor())
        .withClasspath(classpath)
        .withOptions(options.toArray())
        .compile(sources);
  }

  private static List<String> generatedSources(Compilation compilation) {
    return compilation.generatedSourceFiles().stream()
        .map(file -> file.getName().replaceFirst("^/?SOURCE_OUTPUT/", "").replace(".java", "").replace('/', '.'))
        .toList();
  }

  /** Compiles the entities and leaves their class files where the next module finds them, as a JAR would. */
  private Compilation compileDomain(String... extraOptions) throws IOException {
    var options = new ArrayList<>(List.of(REPOSITORY_PACKAGE, SERVICE_PACKAGE, CONTROLLER_PACKAGE));
    options.addAll(List.of(extraOptions));
    var compilation = compile(List.of(), options, AUTHOR, BOOK);
    assertThat(compilation).succeeded();
    for (var file : compilation.generatedFiles()) {
      if (file.getKind() != JavaFileObject.Kind.CLASS) continue;
      var target = domainClasses.resolve(file.getName().replaceFirst("^/?CLASS_OUTPUT/", ""));
      Files.createDirectories(target.getParent());
      try (var content = file.openInputStream()) {
        Files.copy(content, target);
      }
    }
    return compilation;
  }

  private Compilation compileAgainstDomain(List<String> options, JavaFileObject... sources) {
    return compile(List.of(domainClasses.toFile()), options, sources);
  }

  @Test
  void generatesControllersWithTheEntitiesByDefault() throws IOException {
    assertThat(generatedSources(compileDomain())).containsExactlyInAnyOrder(
        "shop.repository.AuthorForgeRepository",
        "shop.repository.BookForgeRepository",
        "shop.service.AuthorForgeService",
        "shop.controller.AuthorForgeController"
    );
  }

  @Test
  void leavesControllersOutOfTheEntityModule() throws IOException {
    assertThat(generatedSources(compileDomain(DEFER)))
        .contains("shop.service.AuthorForgeService", "shop.repository.AuthorForgeRepository")
        .noneMatch(name -> name.endsWith("ForgeController"));
  }

  @Test
  void generatesDeferredControllersInTheApiModule() throws IOException {
    compileDomain(DEFER);

    var api = compileAgainstDomain(
        List.of(REPOSITORY_PACKAGE, SERVICE_PACKAGE, CONTROLLER_PACKAGE, FROM_DEPENDENCIES), APPLICATION);

    assertThat(api).succeeded();
    assertThat(generatedSources(api)).containsExactly("shop.controller.AuthorForgeController");
  }

  @Test
  void deferredControllerIsTheSameAsTheOneGeneratedWithTheEntities() throws IOException {
    var single = compile(List.of(), List.of(REPOSITORY_PACKAGE, SERVICE_PACKAGE, CONTROLLER_PACKAGE), AUTHOR, BOOK);
    compileDomain(DEFER);
    var api = compileAgainstDomain(
        List.of(REPOSITORY_PACKAGE, SERVICE_PACKAGE, CONTROLLER_PACKAGE, FROM_DEPENDENCIES), APPLICATION);

    var expected = single.generatedSourceFile("shop.controller.AuthorForgeController").orElseThrow().getCharContent(true);
    assertThat(api).generatedSourceFile("shop.controller.AuthorForgeController")
        .contentsAsUtf8String().isEqualTo(expected.toString());
    assertThat(expected.toString()).contains("/{id}/books", "getOrCreate", "hasRole('ADMIN')", "writers");
  }

  @Test
  void generatesNothingInAModuleThatDoesNotAskForControllers() throws IOException {
    compileDomain(DEFER);

    var worker = compileAgainstDomain(List.of(), APPLICATION);

    assertThat(worker).succeeded();
    assertThat(generatedSources(worker)).isEmpty();
  }

  @Test
  void generatesOnlyForItsOwnEntitiesWhenTheyRelateToADependency() throws IOException {
    compileDomain(DEFER);
    var review = JavaFileObjects.forSourceString("worker.Review", """
        package worker;

        import com.kivojenko.spring.forge.annotation.WithService;
        import com.kivojenko.spring.forge.annotation.endpoint.WithEndpoints;
        import jakarta.persistence.*;
        import shop.model.Author;

        @Entity
        @WithService
        public class Review {
          @Id @GeneratedValue private Long id;
          @WithEndpoints(read = true) @ManyToOne private Author author;
          public Long getId() { return id; }
          public void setId(Long id) { this.id = id; }
          public Author getAuthor() { return author; }
          public void setAuthor(Author author) { this.author = author; }
        }
        """);

    var worker = compileAgainstDomain(List.of(REPOSITORY_PACKAGE, SERVICE_PACKAGE, CONTROLLER_PACKAGE), review);

    assertThat(worker).succeeded();
    assertThat(generatedSources(worker))
        .containsExactlyInAnyOrder("shop.repository.ReviewForgeRepository", "shop.service.ReviewForgeService");
  }

  @Test
  void failsClearlyWhenThePackagesDifferFromTheEntityModule() throws IOException {
    compileDomain(DEFER);

    var api = compileAgainstDomain(List.of(CONTROLLER_PACKAGE, FROM_DEPENDENCIES), APPLICATION);

    assertThat(api).failed();
    assertThat(api).hadErrorContaining("Cannot generate AuthorForgeController: shop.model.AuthorForgeService is not on the classpath");
  }

  @Test
  void warnsWhenNoDependencyDeferredAController() {
    var api = compile(List.of(), List.of(FROM_DEPENDENCIES), APPLICATION);

    assertThat(api).succeeded();
    assertThat(api).hadWarningContaining("no dependency was compiled with controller.generate: false");
  }

  @Test
  void settingsOfOneCompilationDoNotReachTheNext() {
    compile(List.of(), List.of(REPOSITORY_PACKAGE, SERVICE_PACKAGE, CONTROLLER_PACKAGE, DEFER), AUTHOR, BOOK);

    var next = compile(List.of(), List.of(), BOOK, AUTHOR);

    assertThat(next).succeeded();
    assertThat(generatedSources(next)).containsExactlyInAnyOrder(
        "shop.model.AuthorForgeRepository",
        "shop.model.BookForgeRepository",
        "shop.model.AuthorForgeService",
        "shop.model.AuthorForgeController"
    );
  }
}
