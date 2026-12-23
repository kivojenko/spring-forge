<div align="center">

# Spring Forge

**Compile-time code generation for Spring Boot.**

Annotate a JPA entity — get its repository, service, REST controller and QueryDSL filter
generated *before* the application starts. No reflection, no runtime proxies, no magic at boot.

[![Maven Central](https://img.shields.io/maven-central/v/com.kivojenko.spring.forge/spring-forge-bom?style=flat-square&logo=apachemaven&label=Maven%20Central)](https://central.sonatype.com/artifact/com.kivojenko.spring.forge/spring-forge-bom)
[![Javadoc](https://img.shields.io/badge/Javadoc-docs.kivojenko.com-1f6feb?style=flat-square)](https://docs.kivojenko.com)
[![Java](https://img.shields.io/badge/Java-21-orange?style=flat-square&logo=openjdk)](https://openjdk.org/projects/jdk/21/)
[![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4.0-6DB33F?style=flat-square&logo=springboot)](https://spring.io/projects/spring-boot)
[![License](https://img.shields.io/badge/License-Apache%202.0-blue?style=flat-square)](LICENSE)

</div>

---

## Contents

- [Why](#why)
- [Install](#install)
- [Quick start](#quick-start)
- [Annotations](#annotations)
- [The generated REST API](#the-generated-rest-api)
- [Association endpoints](#association-endpoints)
- [Filtering](#filtering)
- [Extension points](#extension-points)
- [Configuration](#configuration)
- [How it works](#how-it-works)
- [Project layout](#project-layout)
- [Building from source](#building-from-source)
- [License](#license)

---

## Why

A CRUD resource in Spring is three files of boilerplate that never change shape: a repository
interface, a service that wraps it, a controller that wraps that. Spring Forge writes them for you
during `javac`, as ordinary Java source you can read, debug, step through and override.

```java
@Entity
@Table(name = "authors")
@WithRestController
@GetOrCreate
@Getter @Setter @Builder @AllArgsConstructor @RequiredArgsConstructor
public class Author implements HasName {

  @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(nullable = false, unique = true)
  private String name;

  @OneToMany(mappedBy = "author", cascade = CascadeType.ALL, orphanRemoval = true)
  @WithEndpoints
  @Builder.Default
  private List<Book> books = new ArrayList<>();
}
```

Compiling that entity produces three files in `build/generated/sources/annotationProcessor`:

```
AuthorForgeRepository.java   interface extends JpaRepository<Author, Long>, HasNameRepository<Author>
AuthorForgeService.java      @Service extends ForgeService<Author, Long, AuthorForgeRepository>
AuthorForgeController.java   @RestController @RequestMapping("authors") extends ForgeController<…>
```

…and a live REST resource:

```
GET|POST         /authors                    PATCH   /authors/{id}
GET|HEAD         /authors/{id}               DELETE  /authors/{id}
PUT              /authors/{id}               GET     /authors/count
POST             /authors/get-or-create?name=Ursula
GET|POST         /authors/{id}/books         DELETE  /authors/{id}/books/{bookId}
```

> [!NOTE]
> Everything is generated at compile time. If it does not compile, you find out during the build —
> not on the first request in production.

---

## Install

### Requirements

| | |
|---|---|
| Java | 21+ |
| Spring Boot | 4.0.x |
| Required | `spring-boot-starter-data-jpa`, `spring-boot-starter-webmvc` (for controllers) |
| Jackson | 2 or 3, whichever the application has (Jackson 2 when it has both); the application's own mapper when it has exactly one |
| Required for `@FilterField` | QueryDSL (`querydsl-jpa` + `querydsl-apt`) and Lombok — generated filter DTOs use both |

### Using the BOM

`spring-forge-bom` is a bill of materials: a `pom`-only artifact that pins every Spring Forge module
to one version. Import it once and declare the modules **without versions** — they can never drift
apart, and upgrading is a one-line change.

| Managed by the BOM | Not managed |
|---|---|
| `forge-annotations`, `forge-config`, `forge-processor`, `forge-runtime` | Spring Boot, QueryDSL, Lombok and everything else — those stay under your control |

The three modules land on three *different* configurations, because they play three different roles:

| Module | Configuration | Why |
|---|---|---|
| `forge-annotations` | `compileOnly` / `provided` | `CLASS` retention — needed to compile, never at runtime |
| `forge-runtime` | `implementation` | Generated classes extend `ForgeService` / `ForgeController` |
| `forge-processor` | `annotationProcessor` | Runs during `javac`, not part of your app |

`forge-runtime` does not bring QueryDSL: an application with filters declares the version it generates its
`Q` classes with, as in the [complete build file](#a-complete-build-file).

#### Gradle (Kotlin DSL)

```kotlin
dependencies {
    val forgeBom = platform("com.kivojenko.spring.forge:spring-forge-bom:0.1.39")
    implementation(forgeBom)
    compileOnly(forgeBom)
    annotationProcessor(forgeBom)

    compileOnly("com.kivojenko.spring.forge:forge-annotations")
    implementation("com.kivojenko.spring.forge:forge-runtime")
    annotationProcessor("com.kivojenko.spring.forge:forge-processor")
}
```

> [!IMPORTANT]
> A `platform()` only constrains the configuration it is added to, and `compileOnly` and
> `annotationProcessor` do not extend `implementation`. Add the BOM to all three, or the versionless
> `forge-annotations` and `forge-processor` declarations will fail to resolve.

<details>
<summary>Gradle with the <code>io.spring.dependency-management</code> plugin</summary>

If your build already applies `io.spring.dependency-management` (Spring Initializr adds it to Gradle
projects), an imported BOM applies to every configuration at once, so one import is enough:

```kotlin
plugins {
    id("io.spring.dependency-management") version "1.1.7"
}

dependencyManagement {
    imports {
        mavenBom("com.kivojenko.spring.forge:spring-forge-bom:0.1.39")
    }
}

dependencies {
    compileOnly("com.kivojenko.spring.forge:forge-annotations")
    implementation("com.kivojenko.spring.forge:forge-runtime")
    annotationProcessor("com.kivojenko.spring.forge:forge-processor")
}
```

</details>

<details>
<summary>Maven</summary>

```xml
<dependencyManagement>
  <dependencies>
    <dependency>
      <groupId>com.kivojenko.spring.forge</groupId>
      <artifactId>spring-forge-bom</artifactId>
      <version>0.1.39</version>
      <type>pom</type>
      <scope>import</scope>
    </dependency>
  </dependencies>
</dependencyManagement>

<dependencies>
  <dependency>
    <groupId>com.kivojenko.spring.forge</groupId>
    <artifactId>forge-annotations</artifactId>
    <scope>provided</scope>
  </dependency>
  <dependency>
    <groupId>com.kivojenko.spring.forge</groupId>
    <artifactId>forge-runtime</artifactId>
  </dependency>
</dependencies>

<build>
  <plugins>
    <plugin>
      <groupId>org.apache.maven.plugins</groupId>
      <artifactId>maven-compiler-plugin</artifactId>
      <configuration>
        <annotationProcessorPaths>
          <path>
            <groupId>com.kivojenko.spring.forge</groupId>
            <artifactId>forge-processor</artifactId>
            <version>0.1.39</version>
          </path>
        </annotationProcessorPaths>
      </configuration>
    </plugin>
  </plugins>
</build>
```

> [!NOTE]
> `annotationProcessorPaths` is resolved by `maven-compiler-plugin`, separately from
> `<dependencies>`. Keep the explicit `<version>` there, or use `maven-compiler-plugin` 3.12.0+,
> which can take it from `<dependencyManagement>`.

</details>

### A complete build file

<details>
<summary>build.gradle.kts for a Spring Boot 4 application using Spring Forge</summary>

```kotlin
plugins {
    java
    id("org.springframework.boot") version "4.0.6"
    id("io.spring.dependency-management") version "1.1.7"
}

group = "com.example"
version = "0.0.1-SNAPSHOT"

java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(21))
}

repositories {
    mavenCentral()
}

dependencies {
    // --- Spring Forge, versions from the BOM ---
    val forgeBom = platform("com.kivojenko.spring.forge:spring-forge-bom:0.1.39")
    implementation(forgeBom)
    compileOnly(forgeBom)
    annotationProcessor(forgeBom)

    compileOnly("com.kivojenko.spring.forge:forge-annotations")
    implementation("com.kivojenko.spring.forge:forge-runtime")
    annotationProcessor("com.kivojenko.spring.forge:forge-processor")

    // --- Spring ---
    implementation("org.springframework.boot:spring-boot-starter-data-jpa")
    implementation("org.springframework.boot:spring-boot-starter-webmvc")
    runtimeOnly("org.postgresql:postgresql")

    // --- Required for @FilterField ---
    implementation("io.github.openfeign.querydsl:querydsl-core:7.1")
    implementation("io.github.openfeign.querydsl:querydsl-jpa:7.1")
    annotationProcessor("io.github.openfeign.querydsl:querydsl-apt:7.1:jpa")

    compileOnly("org.projectlombok:lombok")
    annotationProcessor("org.projectlombok:lombok")

    // --- Entity metadata for the processor ---
    annotationProcessor("jakarta.persistence:jakarta.persistence-api")
    annotationProcessor("jakarta.annotation:jakarta.annotation-api")
}

tasks.test {
    useJUnitPlatform()
}
```

</details>

### Without the BOM

Perfectly fine — just pin each module yourself and keep the versions identical:

```kotlin
dependencies {
    compileOnly("com.kivojenko.spring.forge:forge-annotations:0.1.39")
    implementation("com.kivojenko.spring.forge:forge-runtime:0.1.39")
    annotationProcessor("com.kivojenko.spring.forge:forge-processor:0.1.39")
}
```

A complete, runnable setup lives in [`forge-example`](forge-example).

---

## Quick start

**1. Annotate an entity.**

```java
@Entity
@WithRestController
public class Person {
  @Id @GeneratedValue
  private Long id;
  private String name;
}
```

**2. Build.** `@WithRestController` implies a service, which implies a repository, so all three are
generated next to the entity (or into the packages you configure):

```java
public interface PersonForgeRepository extends JpaRepository<Person, Long> {}

@Service
public class PersonForgeService extends ForgeService<Person, Long, PersonForgeRepository> {}

@RestController
@RequestMapping("persons")
public class PersonForgeController
    extends ForgeController<Person, Long, PersonForgeRepository, PersonForgeService> {}
```

**3. Call it.** `GET /persons?page=0&size=20`, `POST /persons`, `PATCH /persons/1`, …

> [!TIP]
> The base path defaults to the pluralised, decapitalised entity name: `Person → persons`,
> `Category → categories`. A name already ending in `s` is left alone (`Address → address`).
> Override it with `@WithRestController(path = "people")`.

---

## Annotations

### Trigger annotations

Each one implies the layers below it, so you only ever annotate for the topmost layer you want.

| Annotation | Generates | Implies |
|---|---|---|
| `@WithJpaRepository` | repository | — |
| `@WithService` | service | repository |
| `@GetOrCreate` | `getOrCreate` method (+ endpoint if a controller exists) | service, repository |
| `@WithRestController` | controller | service, repository |

<details>
<summary>Attributes</summary>

**`@WithJpaRepository`**

| Attribute | Default | Description |
|---|---|---|
| `packageName` | `""` | Sub-package appended to the base package for generated types |
| `makeAbstract` | `false` | Mark the generated repository interface `abstract` |
| `interfaces` | `{}` | Extra interfaces the repository should extend — see [generic repository interfaces](#generic-repository-interfaces) |

**`@WithService`**

| Attribute | Default | Description |
|---|---|---|
| `packageName` | `""` | Sub-package appended to the base package |
| `makeAbstract` | `false` | Mark the service `abstract` and omit `@Service`, so a subclass becomes the bean |

**`@WithRestController`**

| Attribute | Default | Description |
|---|---|---|
| `path` | pluralised entity name | Base path of the resource |
| `packageName` | `""` | Sub-package appended to the base package |
| `makeAbstract` | `false` | Mark the controller `abstract` and omit `@RestController`/`@RequestMapping`, so a subclass can map it |
| `readOnly` | `false` | Generate only the read endpoints — see [Read-only controllers](#read-only-controllers) |
| `access` | `""` | Spring Security expression required for every endpoint — see [Access rules](#access-rules) |
| `readAccess` | `""` | Expression for `GET`/`HEAD` endpoints; overrides `access` |
| `writeAccess` | `""` | Expression for `POST`/`PUT`/`PATCH`/`DELETE` endpoints; overrides `access` |
| `allowSlashes` | `false` | Allow slashes in default endpoints by id (e.g. `/{*id}`); `String` ids only; an id that itself starts with a slash needs `//` in the URL, which Spring Security refuses by default |
| `view` | `Void.class` | Jackson JSON view (`@JsonView`) applied to controller and standard CRUD endpoints as default |
| `listView` | `Void.class` | Jackson JSON view (`@JsonView`) applied to list endpoints (e.g. `/entities` / `findAll`) |
| `detailView` | `Void.class` | Jackson JSON view (`@JsonView`) applied to detail endpoints (e.g. `/entities/{id}` / `getById`) |
| `sort` | `{}` | Default sort properties applied to list endpoints (e.g. `{"name"}`, `{"name,desc"}`) |
| `listType` | `ListType.PAGE` | Return type of `GET /{path}`: `PAGE` returns a `Page` (accepts `page`, `size`, `sort`); `LIST` returns a plain `List` of every match (accepts `sort` only) |

**`@GetOrCreate`**

| Attribute | Default | Description |
|---|---|---|
| `fields` | `{"name"}` | Lookup/creation key; several fields form a composite key. Supports nested paths such as `"country.code"` and [collection elements](#collection-keys) such as `"tags.code"` |
| `path` | `"/get-or-create"` | Endpoint path, relative to the resource |
| `ignoreCase` | `true` | Case-insensitive lookup for the `String` fields of the key; ignored for other types |

> [!IMPORTANT]
> `packageName` is a *sub-package*, appended to the configured (or entity's own) base package.
> The first non-blank `packageName` among the three trigger annotations applies to all generated types.

</details>

### `@GetOrCreate` in detail

```java
@Entity
@WithRestController
@GetOrCreate                      // defaults to the "name" field; entity implements HasName
public class Role implements HasName { … }
```

```java
// generated in RoleForgeService
@Transactional
public Role getOrCreate(String name) {
  return repository.findByNameIgnoreCase(name).orElseGet(() -> createSafely(name));
}

protected Role create(String name) {
  return Role.builder().name(name).build();   // Lombok @Builder, or ctor + setter
}
```

`createSafely` catches `DataIntegrityViolationException` and re-reads, so concurrent callers converge
on a single row instead of blowing up. Any field works, including a nested one:

```java
@GetOrCreate(fields = "sku")            // POST /products/get-or-create?sku=SKU-1
@GetOrCreate(fields = "country.code")   // POST /offices/get-or-create?country.code=EE
```

A nested key field must end at the related entity's ID. When the entity is created, the related entity is
fetched by that ID or created if it does not exist yet, so `?country.code=FI` also creates country `FI`.
Relations with a database-generated ID (`@GeneratedValue`) cannot be created from a key and are linked by reference.

Several fields form a composite key: the entity is looked up by all of them and created with all of them set.

```java
@GetOrCreate(fields = {"name", "country.code"})   // POST /offices/get-or-create?name=HQ&country.code=EE
```

```java
// generated in OfficeForgeService
public Office getOrCreate(String name, String countryCode) {
  return repository.findByNameIgnoreCaseAndCountry_CodeIgnoreCase(name, countryCode)
      .orElseGet(() -> createSafely(name, countryCode));
}
```

`@GetOrCreate` is repeatable. Declare it once per lookup key; the generated methods are then named
after the key's fields, and the endpoints share the path, told apart by the request parameters:

```java
@GetOrCreate(fields = "sku")                       // POST /products/get-or-create?sku=SKU-1
@GetOrCreate(fields = "name", ignoreCase = false)  // POST /products/get-or-create?name=Widget
@GetOrCreate(fields = {"brand", "name"})           // POST /products/get-or-create?brand=Acme&name=Anvil
public class Product { … }
```

```java
// generated in ProductForgeService
public Product getOrCreateBySku(String sku) { … }
public Product getOrCreateByName(String name) { … }
public Product getOrCreateByBrandAndName(String brand, String name) { … }
```

When a request carries the parameters of several keys, Spring picks the mapping with the most matching
parameters, so `?brand=Acme&name=Anvil` goes to the composite key rather than to `name` alone.

With a single annotation the names stay `getOrCreate` / `create` / `createSafely`. If a `@FilterField`
already generates `findBy<Field>` for the same field, the lookup uses `findOneBy<Field>` instead.

#### Collection keys

A key field may go through a collection: the entity matches when **any** element has the given value, and a
created entity gets the value added to the collection. Two shapes are supported:

| Collection | Key path | Lookup matches | On create |
|---|---|---|---|
| `@ElementCollection Set<String> synonyms` | `"synonyms"` | any synonym equal to the value | the value is added |
| `@ManyToMany Set<Cas> casNumbers` | `"casNumbers.number"` (the element's `@Id`) | any element with that ID | the element is added, fetched by its ID or created if missing |

The collection may sit inside `@Embedded` objects, and collection keys combine with plain fields and with
other `@GetOrCreate`s like any other key:

```java
@Embeddable
public class NumberReferences {
  @ManyToMany private Set<Cas> casNumbers;   // Cas: @Id String number
}

@Entity
@WithRestController
@GetOrCreate(fields = "numberReferences.casNumbers.number")  // POST /chemicals/get-or-create?numberReferences.casNumbers.number=7732-18-5
@GetOrCreate(fields = "synonyms")                            // POST /chemicals/get-or-create?synonyms=Aqua
@GetOrCreate(fields = {"name", "hazards.code"})              // POST /chemicals/get-or-create?name=Ethanol&hazards.code=H225
public class Chemical {
  @Embedded private NumberReferences numberReferences;
  @ElementCollection private Set<String> synonyms;
  @ManyToMany private List<Hazard> hazards;                  // Hazard: @Id String code
}
```

```java
// generated in ChemicalForgeService
public Chemical getOrCreateByNumberReferencesCasNumbersNumber(String numberReferencesCasNumbersNumber) {
  return repository.findFirstByNumberReferences_CasNumbers_NumberIgnoreCaseOrderByIdAsc(numberReferencesCasNumbersNumber)
      .orElseGet(() -> createSafelyByNumberReferencesCasNumbersNumber(numberReferencesCasNumbersNumber));
}

protected Chemical createByNumberReferencesCasNumbersNumber(String numberReferencesCasNumbersNumber) {
  var entity = Chemical.builder().build();
  if (entity.getNumberReferences() == null) entity.setNumberReferences(new NumberReferences());
  if (entity.getNumberReferences().getCasNumbers() == null) entity.getNumberReferences().setCasNumbers(new LinkedHashSet<>());
  entity.getNumberReferences().getCasNumbers().add(getOrCreateCas(numberReferencesCasNumbersNumber));
  return entity;
}
```

- **Lookup.** Since several entities (or several elements of one entity) can match, the finder is
  `findFirstBy…OrderBy<Id>Asc`: the entity with the lowest ID wins. `ignoreCase` applies to `String` elements.
- **Missing elements.** As with [nested keys](#getorcreate-in-detail), an element entity whose ID is assigned
  (not `@GeneratedValue`) is created when missing, through a `getOrCreate<Element>` helper on the service
  (`getOrCreateCas` above). An element with a database-generated ID is linked with `entityManager.getReference`
  and must already exist.
- **Initialization.** A `null` collection is initialized (`LinkedHashSet` for sets, `ArrayList` for lists, or
  the declared class when it is concrete), and so is a `null` `@Embedded` object (public no-arg constructor or
  Lombok builder). A `@Builder.Default` collection is used as is.

These shapes are rejected at compile time with an `Unsupported @GetOrCreate key` error:
a `Map`; a collection of entities not keyed by the element's `@Id` (`tags.name`, or just `tags`);
a path continuing past a collection of basic values; a collection of `@Embeddable` values; the inverse
(`mappedBy`) side of an association, where adding an element would not be persisted; and a collection
reached through a related entity (`owner.tags.code`) rather than through `@Embedded` objects.

### `@WithEndpoints`

Placed on an association field to expose that relation over REST. See
[association endpoints](#association-endpoints) for the exact routes.

| Attribute | Default | Description |
|---|---|---|
| `path` | field name | Path segment for the association |
| `read` | `true` | `GET` the associated entity/collection |
| `addNew` | `true` | `POST` a brand-new entity into the association |
| `linkExisting` | `true` | `PUT` an existing entity into the association (`@ManyToOne`, `@ManyToMany`) |
| `remove` | `true` | `DELETE` the link |
| `view` | `Void.class` | Jackson JSON view (`@JsonView`) applied to association endpoints; on a collection, it also decides what is fetched — see [fetching what a view writes](#fetching-what-a-view-writes) |
| `sort` | `{}` | Default sort properties applied to the generated GET endpoint (e.g. `{"name"}`, `{"name,desc"}`) |

### `@WithGetEndpoint`

Placed on a **public entity method returning a generic collection**, it exposes that method per
instance:

| Attribute | Default | Description |
|---|---|---|
| `path` | method name | Endpoint path segment relative to the resource |
| `view` | `Void.class` | Jackson JSON view (`@JsonView`) applied to the GET endpoint |
| `sort` | `{}` | Default sort properties applied to the generated GET endpoint (e.g. `{"name"}`, `{"name,desc"}`) |

```java
@WithGetEndpoint
@JsonIgnore
public List<String> getBooksTitles() {
  return books.stream().map(Book::getTitle).toList();
}
```

```java
// generated in AuthorForgeController
@GetMapping("/{id}/booksTitles")
public Iterable<String> getBooksTitles(@PathVariable Long id) {
  return getById(id).getBooksTitles();
}
```

Methods returning a single, non-generic value are supported too; the endpoint then returns that
type directly:

```java
@WithGetEndpoint
@JsonIgnore
public Integer getBooksCount() {
  return books.size();
}
// → @GetMapping("/{id}/booksCount") public Integer getBooksCount(@PathVariable Long id)
```

| Attribute | Default | Description |
|---|---|---|
| `path` | derived from method name | Path segment for the endpoint |
| `view` | `Void.class` | Jackson JSON view (`@JsonView`) applied to the endpoint |

The path is `path()` when set, otherwise the method name with a leading `get` stripped and
decapitalised.

---

## The generated REST API

For a resource mapped at `/{path}`:

| Method | Path | Success | Description |
|:---|:---|:---:|:---|
| `GET` | `/{path}` | 200 | Paged list — accepts `page`, `size`, `sort` and every filter parameter (plain list with `sort` only when `listType = LIST`) |
| `POST` | `/{path}` | 201 | Create |
| `GET` | `/{path}/{id}` | 200 | Read one |
| `HEAD` | `/{path}/{id}` | 200 | Existence check |
| `PUT` | `/{path}/{id}` | 201 | Full update |
| `PATCH` | `/{path}/{id}` | 200 | Partial update from a JSON object |
| `DELETE` | `/{path}/{id}` | 204 | Delete |
| `GET` | `/{path}/count` | 200 | Row count — accepts the same filter parameters as `GET /{path}` |
| `POST` | `/{path}/get-or-create` | 200 | Only with `@GetOrCreate` |

`GET /{path}` returns a Spring `Page`, so the payload is `{ "content": [...], "totalElements": …, … }`.
The default page size comes from [`getAll.page.size`](#configuration) and is unbounded unless you set it.

> [!WARNING]
> Spring Forge does not register a `@ControllerAdvice`. `getById` on a missing row throws
> `EntityNotFoundException`, which Spring renders as a 500 unless you map it yourself.

### Read-only controllers

`@WithRestController(readOnly = true)` exposes a resource for reading only:

```java
@Entity
@WithRestController(readOnly = true)
@GetOrCreate
public class Planet implements HasName {
    // ...
    @ManyToOne
    @WithEndpoints
    private Galaxy galaxy;
}
```

The controller extends `ForgeReadOnlyController` instead of `ForgeController`, and only these routes are generated:

| Method | Path |
|:---|:---|
| `GET` | `/{path}` |
| `GET` | `/{path}/{id}` |
| `HEAD` | `/{path}/{id}` |
| `GET` | `/{path}/count` |
| `GET` | `/{path}/{id}/{sub}` — the `read` endpoint of each `@WithEndpoints` / `@WithGetEndpoint` |

`POST /{path}`, `PUT`/`PATCH`/`DELETE /{path}/{id}`, `@GetOrCreate` and the `addNew`, `linkExisting` and
`remove` association endpoints are not mapped at all, so requests to them get Spring MVC's own 404 or 405
instead of reaching the service — no security rule needed. Filters, sorting, views and `listType` work as usual.

The generated service is unchanged: `create`, `update`, `patch`, `deleteById`, `getOrCreate` and the association
methods (`addNewGalaxy`, `addExistingGalaxy`, …) are still there for hand-written code, scheduled jobs or a custom
controller.

### Access rules

`access`, `readAccess` and `writeAccess` declare who may call a generated controller. Each is a
[Spring Security expression](https://docs.spring.io/spring-security/reference/servlet/authorization/method-security.html#authorization-expressions)
and is generated as `@PreAuthorize` on the controller's endpoint methods:

```java
// public reads, admin-only writes
@WithRestController(readAccess = "permitAll()", writeAccess = "hasRole('ADMIN')")
public class Announcement { … }

// admins and auditors only, and nothing to write
@WithRestController(readOnly = true, access = "hasAnyRole('ADMIN', 'AUDITOR')")
public class AuditEntry { … }
```

| Endpoints | Rule used |
|---|---|
| Read: `GET /{path}`, `GET /{path}/count`, `GET`/`HEAD /{path}/{id}`, `read` association endpoints, `@WithGetEndpoint` | `readAccess`, else `access` |
| Write: `POST /{path}`, `PUT`/`PATCH`/`DELETE /{path}/{id}`, `@GetOrCreate`, `addNew`/`linkExisting`/`remove` association endpoints | `writeAccess`, else `access` |

A blank rule generates nothing, so controllers without these attributes are unchanged, and setting only
`writeAccess` leaves the reads open. When a write rule is set, the generated controller overrides `create` so
that it carries the annotation too. Callers who fail a rule get Spring Security's usual answer: 401/403 for
anonymous users (depending on your entry point), 403 for authenticated ones.

> [!IMPORTANT]
> The rules are enforced by Spring Security method security. Your application needs `spring-security`
> on the classpath and `@EnableMethodSecurity` on a configuration class; without it the annotations are
> ignored and the endpoints stay open. Spring Forge itself does not depend on Spring Security, so applications
> that do not use these attributes need nothing extra. URL rules in your `SecurityFilterChain` still apply on
> top of them.

With `makeAbstract = true`, the generated methods carry the rules into your subclass. If the subclass
overrides an endpoint method or adds new ones, put `@PreAuthorize` on them yourself.
The service layer is not annotated, so hand-written code calling the service is not checked.

### PUT semantics

`PUT` replaces the entity with the body, so a field left out is cleared. Fields the API hides are the exception, as the
sender cannot know of them: those it does not return, such as write-only ones, and those it does not accept, such as
`@JsonIgnore` and read-only ones. They keep what is stored, which makes it safe to send back what a `GET` returned:

```java
@JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
@ManyToOne(optional = false)
private Sender sender;        // kept, unless the body names another one

@JsonIgnore
@OneToMany(mappedBy = "sender", cascade = CascadeType.ALL, orphanRemoval = true)
private Set<Parcel> parcels;  // kept, and not deleted
```

`null`, an empty collection and the field's default value count as left out. To clear a write-only field, use `PATCH`.
This covers the fields of the entity itself, not those of children sent along with it. What a `@JsonView` hides is
cleared as before.

### PATCH semantics

`PATCH` takes a partial JSON object and merges it into the managed entity:

- values are deserialised with Jackson using each field's generic type, so nested objects and
  generic collections work;
- collections are merged **in place** (`clear()` + `addAll()`), keeping Hibernate's collection
  management and `orphanRemoval` intact;
- fields absent from the body keep their values; `null` clears a field;
- only properties a `POST`/`PUT` body could set are applied: fields marked `@JsonIgnore`,
  `@JsonProperty(access = READ_ONLY)` or listed in a class-level `@JsonIgnoreProperties` are skipped
  silently, as Jackson skips them on `PUT`;
- entity associations given by id — a `@ManyToOne`, an owning-side `@OneToOne` or the elements of a
  `@ManyToMany` — are replaced by the stored row, so the response carries the full referenced
  entity rather than an id-only copy:

  ```json
  { "category": { "id": 8 }, "tags": [{ "id": 1 }, { "id": 2 }], "country": { "code": "EE" } }
  ```

  The id attribute is read from the JPA metamodel, so targets keyed by something other than `id`
  (here `Country.code`) work too. Other properties sent next to the id are ignored — PATCH links
  the row, it does not edit it. An id that matches no row is a `400 Bad Request` naming the entity
  and id. `null` clears a single association and empties a `@ManyToMany`. Objects without an id,
  `@OneToMany` children, `@ElementCollection`s and targets with a composite `@IdClass` are
  deserialised as before;
- the [`fixPatch`](#service-hooks) hook runs on the merged entity just before saving.

`PUT` does not do this lookup: it saves through JPA `merge`, which already loads a non-cascaded
reference by its id, and for a `cascade = MERGE` association copies the body into the referenced
row on purpose — replacing it with the stored row would silently drop that change.

---

## Association endpoints

`@WithEndpoints` generates a different route set per relation type. `{path}` is the resource base
path, `{sub}` the association path, `{subId}` the related entity's id.

| Relation | `read` | `addNew` | `linkExisting` | `remove` |
|---|---|---|---|---|
| `@OneToOne` | `GET /{path}/{id}/{sub}` | `POST /{path}/{id}/{sub}` | — | `DELETE /{path}/{id}/{sub}` |
| `@Embedded` | `GET /{path}/{id}/{sub}` | `POST /{path}/{id}/{sub}` | — | `DELETE /{path}/{id}/{sub}` |
| `@ManyToOne` | `GET /{path}/{id}/{sub}` | `POST /{path}/{id}/{sub}` | `PUT /{path}/{id}/{sub}/{subId}` | `DELETE /{path}/{id}/{sub}/{subId}` |
| `@OneToMany(mappedBy)` | `GET /{path}/{id}/{sub}` | `POST /{path}/{id}/{sub}` | — | `DELETE /{path}/{id}/{sub}/{subId}` |
| `@ManyToMany` | `GET /{path}/{id}/{sub}` | `POST /{path}/{id}/{sub}` | `PUT /{path}/{id}/{sub}/{subId}` | `DELETE /{path}/{id}/{sub}/{subId}` |

`POST` creates and links a new entity from the request body; `PUT` links one that already exists;
`DELETE` unlinks (it does not delete the target row unless JPA cascades say so).

<details>
<summary>Examples</summary>

```java
@Entity
public class Book {
  @Id Long id;

  @ManyToOne
  @WithEndpoints
  Author author;

  @ManyToMany
  @WithEndpoints
  List<Category> categories;
}
```

```
GET    /books/{id}/author                    read the author
POST   /books/{id}/author                    create an author and link it
PUT    /books/{id}/author/{authorId}         link an existing author
DELETE /books/{id}/author/{authorId}         unlink

GET    /books/{id}/categories                list categories
POST   /books/{id}/categories                create a category and link it
PUT    /books/{id}/categories/{categoryId}   link an existing category
DELETE /books/{id}/categories/{categoryId}   unlink
```

```java
@Entity
public class Author {
  @Id Long id;

  @OneToMany(mappedBy = "author")
  @WithEndpoints
  List<Book> books;
}
```

```
GET    /authors/{id}/books                   list this author's books
POST   /authors/{id}/books                   create a book owned by this author
DELETE /authors/{id}/books/{bookId}          unlink the book (sets its author to null)
```

</details>

### Fetching what a view writes

A collection endpoint (`@OneToMany`, `@ManyToMany`) that has a `view` — its own, or the controller's — does not read
the lazy collection of the owner. It calls `ForgeService.readAssociation(id, attribute, view)`, which

1. loads the owner (an unknown id is an `EntityNotFoundException`, as ever);
2. loads the associated entities;
3. for each entity it has loaded, loads the associations that the view can write, plus the `EAGER` ones — one query
   for all the single-valued associations and one per collection — and does the same for what they lead to, until
   nothing new turns up.

The number of statements depends on the shape of the entity graph, never on the number of rows, where reading the
lazy collection costs a select per row for every association behind it.

An association counts as written by the view unless it is `@JsonIgnore`d, write-only (`@JsonProperty(access =
WRITE_ONLY)`) or tagged with a `@JsonView` that the view is not part of (a view is part of the views it extends;
meta-annotations are followed). No `@JsonView` at all counts as written, so the plan can only fetch too much, not too
little. Every `EAGER` association is fetched in the same query as the entity it hangs on, because Hibernate would
otherwise resolve it one row at a time.

> [!NOTE]
> Properties that a getter computes are not followed. If `getTaxons()` reads `organs` and `secretions`, both have to
> be visible properties of the view themselves — or the lazy reads happen as before. Endpoints without a view, and
> `@WithGetEndpoint` methods, are unchanged.

---

## Filtering

`@FilterField` on entity fields generates a filter DTO plus a QueryDSL predicate, and binds it to
`GET /{path}` as query parameters.

```java
@Entity
@WithRestController
public class Product {
  @Id @GeneratedValue Long id;

  @FilterField(stringMatchMode = StringMatchMode.CONTAINS)
  private String name;

  @FilterField(name = "manufacturer")
  private String brand;

  @FilterField(orNull = true)
  private String description;

  @FilterField                                   // EXACT_OR_RANGE by default
  private BigDecimal price;

  @FilterField
  private ProductType type;                      // enum

  @ManyToOne
  @FilterField(targetField = "name", stringMatchMode = StringMatchMode.CONTAINS_IGNORE_CASE)
  private ProductCategory category;

  @ManyToMany
  @FilterField(iterableMatchMode = IterableMatchMode.ANY)
  private Set<Tag> tags = new HashSet<>();
}
```

```java
public class ProductForgeFilter implements HasToPredicate {
  private String name;
  private String manufacturer;
  private String description;
  private BigDecimal price;
  private BigDecimal minPrice;
  private BigDecimal maxPrice;
  private Set<ProductType> types = new HashSet<>();
  private String category;
  private Set<Long> tags = new HashSet<>();

  public BooleanBuilder toPredicate() { … }
}
```

```
GET /products?name=phone&minPrice=100&maxPrice=900&types=ELECTRONICS&category=lectr&tags=1&tags=2
```

The repository also gains matching `findBy…` derived queries, and extends
`QuerydslPredicateExecutor<E>` so the predicate can be paged. A derived query is named after the
property it actually reads, so `targetField` shows up in the method name — `findByCategory_Name(String)`.
Filters that cannot be a derived query at all (collection targets, `IterableMatchMode.AMOUNT`) are
served only by `toPredicate()`.

### Parameter naming

The DTO field name *is* the query parameter name, and it is not always the entity field name:

| Entity field | Generated parameter(s) |
|---|---|
| `String`, `Boolean`, `UUID`, … | same name — `description` |
| `String` with a `*_ANY` string match mode | set of values, **name unchanged** — `name` |
| number/date, `EXACT` | `price` |
| number/date, `RANGE` | `minPrice`, `maxPrice` |
| number/date, `EXACT_OR_RANGE` *(default)* | all three |
| enum | pluralised set — `type` → `types` |
| single association, no `targetField` | pluralised set of **ids** — `country` → `countries` |
| collection association, no `targetField` | set of **ids**, name unchanged — `tags` |
| any association **with** `targetField` | scalar of the target's type, **name unchanged** — `category` |
| collection association **with** `targetField` and `iterableMatchMode = ALL` | set of the target's type, **name unchanged** — `ingredients` |
| collection association with `iterableMatchMode = CHOOSE` | the set above, plus a `String` named `<name>MatchMode` — `tags`, `tagsMatchMode` |
| collection of scalars / `@ElementCollection` | scalar of the element type, **name unchanged** — `keywords` |
| any field with `isPresent = true` | `Boolean` named `has<Field>` — `description` → `hasDescription` |
| `@DiscriminatorColumn` | `List` named after the column — `vehicle_type` → `vehicleType` |

> [!CAUTION]
> Unknown query parameters are silently ignored by Spring's data binding, so a mistyped filter name
> returns *unfiltered* results rather than an error. `category` and `categories` are not
> interchangeable — check the generated DTO when a filter looks like it is doing nothing.

`name` overrides the parameter name explicitly:

```java
@FilterField(name = "manufacturer")
private String brand;              // ?manufacturer=Acme
```

### Match modes

| Attribute | Values | Default |
|---|---|---|
| `stringMatchMode` | `EQUALS`, `EQUALS_IGNORE_CASE`, `CONTAINS`, `CONTAINS_IGNORE_CASE`, `STARTS_WITH`, `STARTS_WITH_IGNORE_CASE`, `ENDS_WITH`, `ENDS_WITH_IGNORE_CASE` | `CONTAINS` |
| `stringMatchMode`, several values | `EQUALS_ANY`, `EQUALS_ANY_IGNORE_CASE`, `CONTAINS_ANY`, `CONTAINS_ANY_IGNORE_CASE`, `STARTS_WITH_ANY`, `STARTS_WITH_ANY_IGNORE_CASE`, `ENDS_WITH_ANY`, `ENDS_WITH_ANY_IGNORE_CASE` | — |
| `comparisonMatchMode` | `EXACT`, `RANGE`, `EXACT_OR_RANGE` | `EXACT_OR_RANGE` |
| `iterableMatchMode` | `ANY`, `ALL`, `AMOUNT`, `CHOOSE` | `ANY` |
| `defaultIterableMatchMode` | `ANY`, `ALL` — used by `CHOOSE` when the request does not pick one | `ANY` |
| `minBoundMode` / `maxBoundMode` | `INCLUDES`, `EXCLUDES` | `INCLUDES` |

Other attributes:

| Attribute | Default | Description |
|---|---|---|
| `name` | field name | Query-parameter / DTO field name |
| `targetField` | `""` | Filter on a field *of* the association or `@Embedded` value (`category.name`, `dye.colorIndex`), or an absolute path from the root entity when placed on a transient field |
| `required` | `false` | Adds `@NotNull` (`@NotBlank` for `String`, `@NotEmpty` for a set of values) to the DTO; the controller validates with `@Valid` |
| `orNull` | `false` | Also match rows where the column is `NULL` |
| `isPresent` | `false` | Presence filter named `has<Field>` unless `name` is set: `true` → `isNotNull()` (`isNotEmpty()` for collections), `false` → `isNull()` / `isEmpty()`. Through a collection (`targetField` crossing one), `true` asks whether some element holds a value and `false` whether none does — `any()….isNotNull().not()`, a `NOT EXISTS` |
| `family` | `""` | Groups this filter with others of the same family; members are OR-ed with each other (`@FilterFamily` on the entity can make it `AND` or `EXISTS`), the family AND-ed with the rest |
| `accentInsensitive` | `false` | Accent-insensitive string match through PostgreSQL `unaccent()` — see [Accent-insensitive matching](#accent-insensitive-matching) |

```java
@FilterField(orNull = true)
@FilterField(isPresent = true)
private String description;        // ?description=… and ?hasDescription=true

@Embedded
@FilterField(targetField = "colorIndex", isPresent = true)
private Dye dye;                   // ?hasDye=true → dye.colorIndex is not null

@OneToMany(mappedBy = "brand")
@FilterField(name = "hasAffiliateLinks", targetField = "variations.affiliateLinks.id", isPresent = true)
private Set<Product> products;     // ?hasAffiliateLinks=false → no product has a variation with a link
```

#### Accent-insensitive matching

`accentInsensitive = true` makes a `String` filter accent-insensitive: the target and the supplied value are
both passed through PostgreSQL's `unaccent()` before the `stringMatchMode` comparison. It is independent
of case, so pair it with an `*_IGNORE_CASE` mode to ignore both.

```java
@FilterField(stringMatchMode = StringMatchMode.CONTAINS_IGNORE_CASE, accentInsensitive = true)
private String brand;
```

```
GET /cosmetics?brand=madara   # finds MÁDARA, Mādara and Madara
GET /cosmetics?brand=mádara   # finds the same rows — accents in the query are ignored too
```

```java
// generated
builder.and(Expressions.stringTemplate("function('unaccent', {0})", entity.brand)
    .containsIgnoreCase(Expressions.stringTemplate("function('unaccent', {0})", Expressions.constant(brand))));
```

It applies wherever the string match mode does — `*_ANY` modes, shared names, collection targets — and
`@FilterSearchField` takes the same attribute. Without it, accents are matched exactly, as before.

> [!IMPORTANT]
> The database needs the `unaccent` extension, which ships with PostgreSQL's contrib modules:
> `CREATE EXTENSION IF NOT EXISTS unaccent;` (e.g. in a Flyway/Liquibase migration). A query on a
> database without it fails with `function unaccent(…) does not exist`. `unaccent()` is not `IMMUTABLE`,
> so a plain index on the column is not used for these matches.

#### Several values at once

Every string match mode has an `*_ANY` twin that takes a *set* of values instead of one. The parameter
keeps its name, and a row matches when **any** of the values matches — using the match of the plain
mode:

```java
@FilterField(stringMatchMode = StringMatchMode.EQUALS_ANY_IGNORE_CASE)
private String name;
```

```java
public class TrackForgeFilter implements HasToPredicate {
  @Builder.Default
  private Set<String> name = new HashSet<>();   // no longer a String
  …
}
```

```
GET /tracks?name=alfa&name=BETA      # name equals either of them, ignoring case
GET /tracks?name=alfa,BETA           # the same set — Spring splits a comma-separated value
```

```java
if (name != null && !name.isEmpty()) {
  var __nameBuilder = new BooleanBuilder();
  for (var __nameValue : name) {
    if (__nameValue == null || __nameValue.isBlank()) {
      continue;
    }
    __nameBuilder.or(entity.name.equalsIgnoreCase(__nameValue));
  }
  if (__nameBuilder.hasValue()) {
    builder.and(__nameBuilder);
  }
}
```

Blank values contribute nothing, so sending one value filters exactly like the plain mode does and a
parameter sent empty leaves the query untouched. Everything else keeps working the way it does for a
single value:

| Combined with | Effect |
|---|---|
| `orNull` | rows where the column is `NULL` match as well |
| `family` | the parameter joins the family as a single member, OR-ed (or AND-ed) with the others |
| a collection target (`@ElementCollection`) | matched element-wise inside one `exists` — any value against any element |
| `name` shared by several fields | every value is matched against every target |
| `required` | the DTO field gets `@NotEmpty` instead of `@NotBlank` |

> [!NOTE]
> Only `toPredicate()` takes several values. The derived query stays single-valued — `findByName(String)` —
> so the repository is unchanged by the mode.

#### One parameter, several targets

`@FilterField` is repeatable, and mappings may share a `name`. A `String` parameter then matches any of its
targets. A `Boolean` one asks whether any of them is set: `true` matches rows with at least one target set,
`false` rows with none set. Any other type reads only the first mapping.

```java
@FilterField(name = "uvFilter")
@FilterField
private boolean chemicalUvFilter;

@FilterField(name = "uvFilter")
@FilterField
private boolean mineralUvFilter;
```

```
GET /lotions?uvFilter=true          # a chemical or a mineral UV filter, or both
GET /lotions?uvFilter=false         # neither
GET /lotions?chemicalUvFilter=true  # a chemical UV filter, whatever else
```

The repository gets one finder per property, however many parameters read it — here `findByChemicalUvFilter`
and `findByMineralUvFilter`.

### Families

Filters are AND-ed together by default. `family` groups a set of them so they are OR-ed with each other
instead, and the group as a whole is AND-ed with everything outside it:

```java
@FilterField(family = "search", stringMatchMode = StringMatchMode.CONTAINS_IGNORE_CASE)
private String title;

@FilterField(family = "search", stringMatchMode = StringMatchMode.CONTAINS_IGNORE_CASE)
private String summary;

@ElementCollection
@FilterField(family = "search", stringMatchMode = StringMatchMode.CONTAINS_IGNORE_CASE)
private List<String> keywords;

@FilterField
private Boolean published;
```

```
GET /articles?title=quantum&summary=quantum&keywords=quantum&published=true
```

matches published articles whose title **or** summary **or** any keyword contains `quantum`:

```java
var __familySearch = new BooleanBuilder();
if (title != null && !title.isBlank()) {
  __familySearch.or(entity.title.containsIgnoreCase(title));
}
if (summary != null && !summary.isBlank()) {
  __familySearch.or(entity.summary.containsIgnoreCase(summary));
}
if (keywords != null && !keywords.isBlank()) { … __familySearch.or(… exists …); }
if (__familySearch.hasValue()) {
  builder.and(__familySearch);
}
if (published != null) {
  builder.and(entity.published.eq(published));
}
```

Every member keeps its own parameter, type and match modes — only the way the predicates are combined
changes. Parameters that are not sent contribute nothing, so sending a single member filters by that
member alone, and a family whose members are all absent leaves the query untouched. Any filter kind can
join a family, including `targetField` paths, collection targets, presence filters and the discriminator
filter; a family with one member behaves exactly like an ungrouped filter.

A range member's min and max describe one condition, so they are AND-ed with each other first and the
resulting range joins the family as a whole:

```java
@FilterField(family = "protection")            // spf, minSpf, maxSpf
private Integer spf;

@FilterField(family = "protection", comparisonMatchMode = ComparisonMatchMode.RANGE) // minMinSpf, maxMinSpf
private Integer minSpf;

@FilterField(family = "protection", comparisonMatchMode = ComparisonMatchMode.RANGE) // minMaxSpf, maxMaxSpf
private Integer maxSpf;
```

```
GET /sunscreens?minSpf=25&maxSpf=35&minMaxSpf=35&maxMaxSpf=45
```

```java
var __familyProtection = new BooleanBuilder();
if (minSpf != null || maxSpf != null) {
  var __spfRange = new BooleanBuilder();
  if (minSpf != null) {
    __spfRange.and(entity.spf.goe(minSpf));
  }
  if (maxSpf != null) {
    __spfRange.and(entity.spf.loe(maxSpf));
  }
  __familyProtection.or(__spfRange);
}
// … the same for minSpf and maxSpf: (spf in 25..35) OR (maxSpf in 35..45)
```

`@FilterFamily` on the entity switches a family to `AND`, so every member that *is* sent has to match.
It is optional — an undeclared family is `OR`:

```java
@Entity
@WithRestController
@FilterFamily(name = "attribution", matchMode = FamilyMatchMode.AND)
public class Article {

  @FilterField(family = "attribution", stringMatchMode = StringMatchMode.CONTAINS_IGNORE_CASE)
  private String author;

  @FilterField(family = "attribution", stringMatchMode = StringMatchMode.CONTAINS_IGNORE_CASE)
  private String section;
  …
}
```

```
GET /articles?author=ada&section=science      # author AND section, not either
```

| Attribute | Default | Description |
|---|---|---|
| `name` | — | The family name, as used by `@FilterField(family = …)` |
| `matchMode` | `OR` | `OR` — any member may match; `AND` — every member that is sent must match; `EXISTS` — see below |

`FamilyMatchMode.EXISTS` goes one step further: at least one of the family's target fields has to *hold a
value*, whether or not any of its parameters is sent. Each member contributes an `isNotNull()` check
(`isNotEmpty()` for a collection), those are OR-ed and required, and every supplied member's own predicate
is AND-ed on top:

```java
@Entity
@WithRestController
// only contacts that can actually be reached are ever listed
@FilterFamily(name = "reachability", matchMode = FamilyMatchMode.EXISTS)
public class Contact {

  @FilterField(family = "reachability", stringMatchMode = StringMatchMode.CONTAINS_IGNORE_CASE)
  private String email;

  @FilterField(family = "reachability", stringMatchMode = StringMatchMode.CONTAINS_IGNORE_CASE)
  private String phone;

  @ElementCollection
  @FilterField(family = "reachability", stringMatchMode = StringMatchMode.CONTAINS_IGNORE_CASE)
  private List<String> handles = new ArrayList<>();
}
```

```java
var __familyReachability = new BooleanBuilder();
__familyReachability.and(entity.email.isNotNull()
    .or(entity.phone.isNotNull())
    .or(entity.handles.isNotEmpty()));
if (email != null && !email.isBlank()) {
  __familyReachability.and(entity.email.containsIgnoreCase(email));
}
…
```

```
GET /contacts                       # every contact with an email, a phone or a handle
GET /contacts?email=example.com     # …of those, the ones whose email matches
```

> [!IMPORTANT]
> `EXISTS` is the one mode that constrains the query even when no member parameter is sent, so it
> permanently narrows the resource's list endpoint. `OR` and `AND` families leave an untouched query alone.

The annotation is repeatable, so one entity can configure several families, and it is inherited from a
`@MappedSuperclass` or entity superclass unless the subclass declares the same name again. Naming a
family no field belongs to has no effect.

> [!NOTE]
> A family only affects `toPredicate()`. The derived `findBy…` queries are per-field and keep AND
> semantics, so an OR search has to go through the filter DTO.

### Multi-field text search (`@FilterSearchField`)

`@FilterSearchField` on entity fields exposes a unified `String search` (or custom named) parameter on the generated filter DTO that matches against any of the annotated fields using `OR` logic:

```java
@Entity
@WithRestController
public class Post {
  @Id @GeneratedValue Long id;

  @FilterSearchField(stringMatchMode = StringMatchMode.CONTAINS_IGNORE_CASE)
  private String title;

  @FilterSearchField(stringMatchMode = StringMatchMode.CONTAINS_IGNORE_CASE)
  private String content;

  @FilterSearchField(targetField = "name", stringMatchMode = StringMatchMode.CONTAINS_IGNORE_CASE)
  private Category category;
}
```

A request like `GET /posts?search=spring` will match posts where `title`, `content`, or `category.name` contains `"spring"` (case-insensitively).

| Attribute | Default | Description |
|---|---|---|
| `stringMatchMode` | `CONTAINS` | String matching mode (`CONTAINS`, `CONTAINS_IGNORE_CASE`, `STARTS_WITH`, `STARTS_WITH_IGNORE_CASE`, `ENDS_WITH`, `ENDS_WITH_IGNORE_CASE`, `EQUALS`, `EQUALS_IGNORE_CASE`, etc.) |
| `accentInsensitive` | `false` | Match accent-insensitively through PostgreSQL `unaccent()`, so `?search=madara` finds `MÁDARA` — see [Accent-insensitive matching](#accent-insensitive-matching) |
| `targetField` | `""` | Target path relative to association/embedded field or absolute path |
| `name` | `""` (resolves to `"search"`) | Search parameter name in the filter DTO |

### Nested and collection paths

`targetField` resolves relative to the annotated association, using QueryDSL `.any()` for
collections:

```java
@ManyToOne
@FilterField(targetField = "name")        // → entity.category.name
private ProductCategory category;

@OneToMany(mappedBy = "ingredient")
@FilterField(targetField = "name")        // → entity.alternativeNames.any().name
private Set<IngredientAlternativeName> alternativeNames;
```

On a collection association the default (`ANY`) takes a **single** value matched against any element.
`iterableMatchMode = ALL` turns the parameter into a **set** of the target's type, and every value must be
found on *some* element. One `any()` per value is AND-ed, so the values may sit on different elements. Each
value is compared with `eq`, whatever the `stringMatchMode`. Blank values are skipped, and `orNull` also
matches rows whose collection is empty:

```java
@OneToMany(mappedBy = "product")
@FilterField(name = "ingredients", targetField = "ingredient.id", iterableMatchMode = IterableMatchMode.ALL)
private Set<ProductToIngredient> productIngredients;
// ?ingredients=a,b (or ?ingredients=a&ingredients=b) → Set<String> ingredients
// → entity.productIngredients.any().ingredient.id.eq("a") AND entity.productIngredients.any().ingredient.id.eq("b")
```

To match **any** of several values instead, keep the default `ANY` and use a `*_ANY` string match mode
(`stringMatchMode = StringMatchMode.EQUALS_ANY`): the values are OR-ed. This works for `String` targets only.
`ALL` does not apply to a target that is itself a collection (`targetField` ending at an `@ElementCollection`),
which keeps the single-value behaviour described below.

`iterableMatchMode = CHOOSE` lets **each request** pick between `ANY` and `ALL`. The parameter is a set of
values (ids, or the target's type with `targetField`), and the filter DTO gets an extra `String`
parameter `<name>MatchMode`: `ALL` or `AND` requires every value to be found on some element, `ANY` or `OR`
at least one of them. The value is case-insensitive; when it is missing or not recognised,
`defaultIterableMatchMode` applies (`ANY` unless set):

```java
@ManyToMany
@FilterField(name = "tagIds", iterableMatchMode = IterableMatchMode.CHOOSE)
private Set<Tag> tags;
// ?tagIds=1,2                       → ANY (the default): products with tag 1 or 2
// ?tagIds=1,2&tagIdsMatchMode=ALL   → products with both tags

@OneToMany(mappedBy = "recipe")
@FilterField(name = "spices", targetField = "spice.id",
    iterableMatchMode = IterableMatchMode.CHOOSE, defaultIterableMatchMode = IterableMatchMode.ALL)
private Set<RecipeSpice> recipeSpices;
// ?spices=1,2                       → ALL (the default here)
// ?spices=1,2&spicesMatchMode=or    → recipes with spice 1 or 2
```

`CHOOSE` applies to collection associations only; a match mode sent without any values filters nothing.

When the **target itself** is a collection of scalars — an `@ElementCollection`, whether reached through
`targetField` or annotated directly — the filter takes a single value of the *element* type and matches it
against every element. `any()` cannot be serialised for a collection nested inside an `@Embedded` value, so
these compile to an `exists` subquery instead:

```java
@Embedded
@FilterField(targetField = "hexColors")   // ?dye=#FF — exists(… from dye.hexColors h where h like '#FF%')
private Dye dye;                          // Dye holds @ElementCollection List<String> hexColors

@ElementCollection
@FilterField                              // ?keywords=warm
private List<String> keywords;
```

`stringMatchMode` / `comparisonMatchMode` apply to each element — a `*_ANY` mode matches any of its
values against any element, inside the same subquery; `isPresent` still asks about the collection itself
(`isNotEmpty()` / `isEmpty()`), and `orNull` also matches rows whose collection is empty.

### Inheritance

For a `@DiscriminatorColumn` hierarchy, a discriminator filter is added automatically — all three
`DiscriminatorType`s are supported, and matching uses QueryDSL `instanceOf` against the mapping:

```java
// VehicleForgeFilter
private List<String> vehicleType;   // ?vehicleType=CAR&vehicleType=TRUCK
```

---

## Extension points

### Reuse over generation

If a repository, service or controller with the expected name already exists in the target package,
Spring Forge **skips generation and uses yours**. That is the escape hatch: write the class by hand,
extend `ForgeService`/`ForgeController` yourself, and the rest of the pipeline still wires up.

### `HasName`

Implementing `HasName` opts an entity into name-based queries:

```java
public interface HasName {
  String getName();
  void setName(String name);
}
```

The generated repository extends `HasNameRepository<E>`:

```java
boolean       existsByName(String name);
boolean       existsByNameIgnoreCase(String name);
Optional<E>   findByName(String name);
Optional<E>   findByNameIgnoreCase(String name);
List<E>       findAllByNameContaining(String name);
List<E>       findAllByNameContainingIgnoreCase(String name, Pageable pageable);
```

The generated service also rejects duplicate names on `create`, and `@GetOrCreate` defaults to this
field.

### Generic repository interfaces

An interface passed to `interfaces` is automatically parameterised with the entity type when it
declares exactly one type parameter:

```java
public interface WithNameTranslation<T> {
  Optional<T> findByNameEnUS(String name);
}

@Entity
@WithJpaRepository(interfaces = WithNameTranslation.class)
public class Organism { … }
```

```java
public interface OrganismForgeRepository
    extends JpaRepository<Organism, Long>, WithNameTranslation<Organism> {}
```

### Service hooks

Override these on a hand-written service that extends the generated one:

| Hook | When |
|---|---|
| `E fixParameters(E entity)` | before `create` and `PUT` update |
| `E fixPatch(E entity)` | after `PATCH` fields are merged into the managed entity, before save |
| `<T> List<T> readAssociation(ID id, String attribute, Class<?> view)` | a collection endpoint that has a view [loads its graph](#fetching-what-a-view-writes) |

`fixPatch` receives the *managed* instance with changes already applied — adjust it in place
(e.g. de-duplicated values); returning a different instance would discard the merged
collections.

### Parent links

The foreign key of a `mappedBy` association is written from the child's reference to its parent, which Jackson and
Lombok builders leave empty. With `forge-runtime` on the classpath, Hibernate fills it in before saving, so this needs
no setter or `@PrePersist` that calls `bed.setGarden(this)`:

```java
@Entity
@WithRestController
public class Garden {
  @OneToMany(mappedBy = "garden", cascade = CascadeType.ALL, orphanRemoval = true)
  private List<GardenBed> beds = new ArrayList<>();
}
```

```http
POST /gardens
{"name": "Kitchen", "beds": [{"name": "A", "plants": [{"name": "Basil"}]}]}
```

- **When** — on every `persist` and `merge`: the generated endpoints, and your own `repository.save(…)` and
  `entityManager.persist(…)`. A child added to an already managed parent that is then only flushed, without a save, is
  not covered.
- **Which** — `@OneToMany(mappedBy)` and `@OneToOne(mappedBy)` children, including `@MapsId` ones and those inside an
  `@Embedded`, at every level that cascades `PERSIST` or `MERGE`. Children without such a cascade are not saved
  through the parent and are left alone.
- **Cost** — no queries: lazy associations that were not read are skipped.

It applies to every entity of the application. To turn it off:

```yaml
spring:
  jpa:
    properties:
      forge:
        parent_links: false
```

### Shared values

Some entities are values that many others refer to, such as a translation stored once per text. Say how one is reused in
a bean, and every field holding it points at the stored row:

```java
@Component
@RequiredArgsConstructor
public class PhraseResolver implements SharedValueResolver<Phrase> {
  private final PhraseForgeRepository repository;

  @Override
  public Phrase resolve(Phrase value) {
    return repository.findById(value.getText()).orElseGet(() -> repository.save(value));
  }
}
```

Without it, a cascading `{"title": {"text": "Hello"}}` inserts a second `Hello` on create, and on update overwrites the
stored one with the few fields that were sent.

- **When** — on every `persist` and `merge`, like [parent links](#parent-links), and before `fixParameters` and
  `fixPatch`.
- **Which** — `@ManyToOne` and owning `@OneToOne` fields of exactly that type, on the saved entity and everything saved
  along with it, embeddables included. The field need not cascade.
- **Not** — collections of shared values, values that are already managed, and saving a shared value itself.
- Returning `null` clears the field. Queries in the resolver do not flush the entity being saved.
- `PATCH` accepts an id that is not stored yet for these types and leaves it to the resolver.

The bean has to be a class, not a lambda, and needs Spring Boot's auto-configuration. Two requests creating the same new
value at once can still collide.

### Trees

Put `@ForgeTree` (from `forge-runtime`) on the parent and, if there is one, on the children of an entity that points at
its own type:

```java
@ForgeTree
@ManyToOne(fetch = FetchType.LAZY)
private Topic parent;

@ForgeTree
@OneToMany(mappedBy = "parent")
private Set<Topic> children = new HashSet<>();
```

Both are then references in requests and responses, whatever else the entity has. An id with another name keeps it
(`{"code": "A"}`).

```json
{"id": 5, "name": "Scrubs", "parent": {"id": 1}, "children": [{"id": 7}, {"id": 9}]}
```

| In a request | Effect |
|---|---|
| `"parent": {"id": 1}` | moves it under 1 |
| `"parent": null`, or left out of a `PUT` | makes it a root |
| `"children": [{"id": 7}]` | makes these its only children; the others become roots |
| `"children": []` | `PATCH`: releases all children. `PUT`: keeps them, see below |
| `children` left out | keeps its children |
| an unknown or missing id, or a loop | `400 Bad Request`, nothing is saved |

Only the id of a reference is read: the other rows are moved, never edited. `fixParameters` and `fixPatch` already see
the stored parent and children.

> [!NOTE]
> A `PUT` cannot tell an empty `children` from a missing one, so it keeps the children for both. Use `PATCH` to release
> them all. Loops are checked on create, `PUT` and `PATCH`, not by an association endpoint on `parent`.

Reading the children of a list of entities takes a query per entity; `@BatchSize` on `children` groups them.

### Stored counts

`@CountOf` (from `forge-runtime`) keeps a column filled with the size of an association, so that lists can show, filter
and sort by it without loading anything:

```java
@OneToMany(mappedBy = "brand")
private Set<Product> products = new HashSet<>();

@CountOf(value = "products", cron = "0 0 3 * * *")
private int numberOfProducts;
```

- `value` — an association, or a path: `"variations.ingredients"` counts each distinct ingredient once. A mapped
  superclass may declare the count of an association its subclasses map. A path that does not exist stops the start.
- `cron` — as in `@Scheduled`: six fields, `${my.property:0 0 3 * * *}`, or `"-"` for never. Every midnight by default.
- The field is an `int` or a `long`, or their wrappers. It is read-only in JSON, and a `PUT` keeps the stored number.

Each recount is one query per column, and only numbers that changed are written. The schedule needs
`@EnableScheduling`.

An instance that should leave recounting to others, like a web instance beside workers, sets `counts.enabled:
false`, or `SPRINGFORGE_COUNTS_ENABLED=false` in its environment.

**Several instances.** If the application has a [ShedLock](https://github.com/lukas-krecan/ShedLock) `LockProvider`
bean, one instance at a time recounts each column. Without one every instance does, which is harmless but repeats the
query. The settings for all counts are in `springforge.yml`:

```yml
counts:
  lock:
    atMostFor: 10m    # the lock is free again after this if its instance dies
    atLeastFor: 10s   # keeps an instance whose clock is behind from repeating a quick recount
```

The lock is named after the entity and the field, such as `CountOf_Brand.numberOfProducts`. Name it yourself if needed:

```java
@CountOf(value = "products", cron = "0 0 3 * * *", lockName = "countBrandProducts")
```

Counts with the same `lockName` and `cron` are recounted together under one lock. A name over 64 characters, the size of
ShedLock's column, stops the start.

Between two runs, recount through the `StoredCounts` bean, which takes no lock:

```java
storedCounts.recount(Brand.class);           // all brands, e.g. after an import
storedCounts.recount(Brand.class, brandId);  // one, within the current transaction
storedCounts.recountAll();
```

### `ForgePersistenceAspect`

AOP hooks around the generated persistence calls. Extend it, implement `entityType()`, mark it
`@Component`:

```java
@Component
@Slf4j
public class AuditLogger extends ForgePersistenceAspect<Product> {

  @Override
  protected Class<Product> entityType() {
    return Product.class;
  }

  @Override
  public void afterCreate(Product product) {
    log.info("Created {}", product);
  }
}
```

| Hook | Fires on |
|---|---|
| `beforeCreate(E)` / `afterCreate(E)` | create |
| `beforeUpdate(E)` / `afterUpdate(E)` | `PUT` update — `afterUpdate` also fires after `PATCH` |
| `beforeDelete(E)` / `afterDelete(E)` | delete |
| `beforeAdd(Object main, Object sub)` / `afterAdd(…)` | association add/link |
| `beforeDelete(Object main, Object sub)` / `afterDelete(…)` | association unlink |

> [!NOTE]
> `PATCH` has no "before" hook: `ForgeService.patch(ID, Map)` never receives the entity, only its id
> and a field map, so there is nothing for AOP to hand you.

### `ForgeReadAspect`

AOP hooks around read calls in `ForgeService`. Extend it, implement `entityType()`, mark it `@Component`:

```java
@Component
@Slf4j
public class ProductReadLogger extends ForgeReadAspect<Product> {

  @Override
  protected Class<Product> entityType() {
    return Product.class;
  }

  @Override
  public void afterGet(Product product) {
    log.info("Loaded {}", product);
  }
}
```

| Hook | Fires on |
|---|---|
| `beforeGet(Object id)` / `afterGet(E)` | `getById` |
| `beforeFindAll()` / `afterFindAll(Iterable<E>)` / `afterFindAll(List<E>)` / `afterFindAll(Page<E>)` | `findAll` (including paged and filtered queries) |
| `beforeReadAssociation(Object id, String attribute)` / `afterReadAssociation(Object id, String attribute, List<?> associatedEntities)` | `readAssociation` |
| `beforeCount()` / `afterCount(long count)` | `count` |
| `beforeExists(Object id)` / `afterExists(Object id, boolean exists)` | `exists` |

---

### Jobs

`@ForgeJob` (from `forge-runtime`) runs a method on a schedule, in one instance of the application at a time, and can
give it a `POST` endpoint. It takes the place of `@Scheduled` and `@SchedulerLock` on the method, and of a controller
that only calls it:

```java
@Service
@ForgeJobGroup("stock")
public class StockJob {

  @ForgeJob(cron = "0 0 2 * * *")
  public void refreshPrices() { … }                  // POST /jobs/stock/refreshPrices

  @ForgeJob(cron = "0 0 3 1 * *", path = "recount", background = true, lockAtMostFor = "24h")
  public void recountEverything() { … }              // POST /jobs/stock/recount
}                                                    // POST /jobs/stock runs both
```

```yml
jobs:
  path: /jobs
  lock:
    atMostFor: 10m               # the lock is free again after this if its instance dies
    atLeastFor: 0s
    name: "{class}_{method}"
```

- `cron` — as in `@Scheduled`, or `"-"` for a job that runs only when asked to. Schedules need `@EnableScheduling`.
- `path` — below `jobs.path` and the path of the group. In a `@ForgeJobGroup` it is the name of the method by default;
  elsewhere a job without one has no endpoint. **No job has an endpoint until `jobs.path` is set.**
- `background` — answers `202 Accepted` at once. Otherwise the answer comes when the job is done: `200 OK`, or the error
  it ended with.
- `name` — what the log calls it, by default the words of the method: `Refresh prices`.
- `lockName`, `lockAtMostFor` — for one job; placeholders work in both.

> [!IMPORTANT]
> Forge does not decide who may start a job. Protect `jobs.path` in your `SecurityFilterChain`.

The lock is taken if the application has a ShedLock `LockProvider` bean, and covers requests and direct calls too. A
call finding it held does nothing. It is taken before the method's transaction starts and released after it ends. Calls
from within the same bean skip it.

A `JobWrapper` bean runs around every job, for example to mark its log lines:

```java
@Bean
JobWrapper jobMarker() {
  return (name, work) -> {
    try (var marker = MDC.putCloseable("job", name)) {
      work.run();
    }
  };
}
```

From code, `forgeJobs.run("stock/recount")` starts a job and `forgeJobs.run("stock")` a group, whose jobs run in the
order of their schedules.

## Configuration

Compile-time configuration lives in `src/main/resources/springforge.yml` of the **consuming**
project. It is read by the annotation processor, not by Spring at runtime, except for
[`counts` and `jobs`](#settings-of-the-running-application).

```yml
repository:
  package: com.example.repository
service:
  package: com.example.service
controller:
  package: com.example.controller
filter:
  package: com.example.filter
getAll:
  page:
    size: 100
```

| Key | Default | Effect |
|---|---|---|
| `repository.package` | entity's package | Base package for generated repositories |
| `service.package` | entity's package | Base package for generated services |
| `controller.package` | entity's package | Base package for generated controllers |
| `filter.package` | entity's package | Base package for generated filters |
| `getAll.page.size` | `Integer.MAX_VALUE` | `@PageableDefault` size on `GET /{path}` |
| `packages.from`, `packages.map` | — | Sub-packages that follow the entity's package, see [below](#packages-that-follow-the-entities) |
| `repository.interfaces` | — | Interfaces for the repositories of all entities of a type, see [below](#repository-interfaces-by-entity-type) |
| `controller.generate` | `true` | `false` leaves controllers to another module, see [below](#controllers-in-another-module) |
| `controller.fromDependencies` | `false` | `true` generates the controllers that dependencies left out |

Per-entity `packageName` attributes are appended to these as a sub-package.

Each key can also be passed as a compiler option, which wins over the file:
`-Aspringforge.controller.generate=false`. The exceptions are `packages.map` and `repository.interfaces`,
which only fit in a file. `-Aspringforge.config=<path>` reads another file instead.

### Settings of the running application

| Key | Default | Effect |
|---|---|---|
| `counts.enabled` | `true` | `false`: this instance never recounts [stored counts](#stored-counts) on their `cron`s, only through the `StoredCounts` bean, e.g. a web instance when workers recount |
| `counts.lock.enabled` | if there is one `LockProvider` | `false` recounts [stored counts](#stored-counts) without a lock, `true` stops the start if there is no `LockProvider` |
| `counts.lock.atMostFor` | `10m` | How long a lock is held if its instance dies; longer than any recount takes |
| `counts.lock.atLeastFor` | `10s` | How long a lock is held at least |
| `jobs.path` | — | Serves the endpoints of [jobs](#jobs) below this path; without it there are none |
| `jobs.lock.enabled` | if there is one `LockProvider` | As `counts.lock.enabled`, for jobs |
| `jobs.lock.atMostFor`, `jobs.lock.atLeastFor` | `10m`, `0s` | As for counts; a job may have its own `lockAtMostFor` |
| `jobs.lock.name` | `{class}_{method}` | What the locks are called |

These are read when the application starts, so a Spring property wins over the file and may differ per environment:
`springforge.counts.lock.at-most-for=30m` in `application.properties`. A compiler option has no effect on them.

### Packages that follow the entities

Instead of repeating `packageName` on every entity, let the generated classes follow the entity's package:

```yml
repository:
  package: com.example.repository
packages:
  from: com.example.model
  map:
    organism: species
    product: product
    product.size: product.measure
```

| Entity in | Repository in | Why |
|---|---|---|
| `com.example.model.brand` | `com.example.repository.brand` | its own path below `from` |
| `com.example.model.organism.taxon` | `com.example.repository.species` | a mapping covers everything below it |
| `com.example.model.product.media` | `com.example.repository.product` | mapping a package to itself flattens it |
| `com.example.model.product.size` | `com.example.repository.product.measure` | the longest mapping wins |
| `com.example.model` or outside it | `com.example.repository` | nothing to follow |

The same goes for services, controllers and filters. A `packageName` on the entity still wins.

### Repository interfaces by entity type

`@WithJpaRepository(interfaces = …)` makes the entity depend on the repository package. A rule does not:

```yml
repository:
  interfaces:
    com.example.model.HasCode: com.example.repository.WithCode
    com.example.model.Dated: [com.example.repository.WithPeriod, com.example.repository.WithYear]
```

Every generated repository of an entity that is a `HasCode`, directly or through a superclass, extends
`WithCode<Entity>`. Interfaces named on the entity are kept. A name that is not on the classpath fails the build.

### Controllers in another module

When several applications share one entity module (say, an API and a background worker), the REST
controllers should exist only in the API. Turn them off where the entities are:

```yml
# domain/src/main/resources/springforge.yml
repository:
  package: com.example.repository
service:
  package: com.example.service
controller:
  package: com.example.controller
  generate: false
```

and on in the module that serves them:

```yml
# api/src/main/resources/springforge.yml
repository:
  package: com.example.repository
service:
  package: com.example.service
controller:
  package: com.example.controller
  fromDependencies: true
```

`domain` still gets its repositories, services and filters. `api` gets the controllers, and hand-written
controllers there can extend them. A module that sets neither key, like the worker, gets no controllers.

- `api` needs the processor and `forge-annotations`, like any module using Spring Forge.
- Use the same `repository`, `service` and `filter` packages, and the same `packages` rules, in both files: they are how `api` finds the
  classes generated in `domain`. The build fails with an explanation if a service is not there.
- `controller.*` and `getAll.page.size` settings are read from the module that generates the controllers.
- Only modules compiled with `generate: false` are picked up.

---

## How it works

1. **Discovery** — `ForgeProcessor` collects every type annotated with a Spring Forge annotation.
2. **Graph expansion** — relations reachable through `@WithEndpoints` are followed, so related
   entities get modelled too.
3. **Modelling** — `JpaEntityModelFactory` builds a `JpaEntityModel` per entity: id, packages,
   requirements, relations, filter fields.
4. **Generation** — `Filter`, `Repository`, `Service` and `Controller` generators emit source with
   [JavaPoet](https://github.com/square/javapoet).
5. **Skip what exists** — anything already present in the target package is left alone.

Generated classes extend the runtime base classes (`ForgeService`, `ForgeController`,
`ForgeAbstractController`), so the behaviour lives in a versioned library while the generated code
stays thin and readable.

> **Design philosophy**
> If code can be generated deterministically at compile time, it should be generated.
> Spring Forge trades flexibility for clarity, safety and maintainability.

---

## Project layout

| Module | What it is |
|---|---|
| [`forge-annotations`](forge-annotations) | The public annotation API — `compileOnly` for consumers |
| [`forge-config`](forge-config) | Compile-time `springforge.yml` loading |
| [`forge-processor`](forge-processor) | The annotation processor: entity models and code generators |
| [`forge-runtime`](forge-runtime) | Base classes for generated code — the only module an application ships |
| [`forge-bom`](forge-bom) | Bill of materials |
| [`forge-example`](forge-example) | Runnable sample app and the integration test suite |

---

## Building from source

```bash
./gradlew build
```

Tests in `forge-example` are integration tests against a real PostgreSQL instance via
[Testcontainers](https://testcontainers.com/), so a running Docker daemon is required:

```bash
./gradlew test
```

Aggregate Javadoc for every module (published to [docs.kivojenko.com](https://docs.kivojenko.com)):

```bash
./gradlew aggregateJavadoc
```

<details>
<summary>Publishing</summary>

Publish with Gradle, then promote the staged repository:

```bash
curl -X POST -u "$OSSRH_USER:$OSSRH_PASS" \
  https://ossrh-staging-api.central.sonatype.com/manual/upload/defaultRepository/com.kivojenko
```

</details>

---

## License

[Apache License 2.0](LICENSE)
