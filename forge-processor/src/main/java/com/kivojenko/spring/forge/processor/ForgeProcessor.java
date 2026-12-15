package com.kivojenko.spring.forge.processor;

import com.kivojenko.spring.forge.annotation.GetOrCreate;
import com.kivojenko.spring.forge.annotation.GetOrCreates;
import com.kivojenko.spring.forge.annotation.WithJpaRepository;
import com.kivojenko.spring.forge.annotation.WithRestController;
import com.kivojenko.spring.forge.annotation.WithService;
import com.kivojenko.spring.forge.config.SpringForgeConfig;
import com.kivojenko.spring.forge.jpa.factory.EndpointRelationResolver;
import com.kivojenko.spring.forge.jpa.factory.JpaEntityModelFactory;
import com.kivojenko.spring.forge.jpa.generator.ControllerGenerator;
import com.kivojenko.spring.forge.jpa.generator.FilterGenerator;
import com.kivojenko.spring.forge.jpa.generator.RepositoryGenerator;
import com.kivojenko.spring.forge.jpa.generator.ServiceGenerator;
import com.kivojenko.spring.forge.jpa.model.base.JpaEntityModel;
import com.kivojenko.spring.forge.jpa.utils.LoggingUtils;
import com.squareup.javapoet.JavaFile;

import javax.annotation.processing.*;
import javax.lang.model.SourceVersion;
import javax.lang.model.element.TypeElement;
import javax.tools.JavaFileObject;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;


/**
 * Annotation processor for generating JPA repositories, services, and REST controllers.
 * It processes entities annotated with {@link WithJpaRepository}, {@link WithService},
 * {@link WithRestController}, or {@link GetOrCreate}.
 */
@SupportedSourceVersion(SourceVersion.RELEASE_21)
public final class ForgeProcessor extends AbstractProcessor {

  private static final String FORGE_ANNOTATIONS = "com.kivojenko.spring.forge.annotation.*";

  private boolean dependencyControllersAdded;
  private boolean repositoryInterfacesChecked;

  /**
   * Starts every compilation from its own configuration and an empty model cache: both are static, and the JVM may be
   * shared with the compilation of another module.
   */
  @Override
  public synchronized void init(ProcessingEnvironment processingEnv) {
    super.init(processingEnv);
    JpaEntityModelFactory.clear();
    JpaEntityModelFactory.setEnv(processingEnv);
    SpringForgeConfig.load(processingEnv);
  }

  /** Controllers of dependencies are generated even in a module without a single Spring Forge annotation. */
  @Override
  public Set<String> getSupportedAnnotationTypes() {
    return Set.of(SpringForgeConfig.controllersFromDependencies ? "*" : FORGE_ANNOTATIONS);
  }

  @Override
  public Set<String> getSupportedOptions() {
    return SpringForgeConfig.supportedOptions();
  }

  @Override
  public boolean process(Set<? extends TypeElement> annotations, RoundEnvironment roundEnv) {
    if (roundEnv.processingOver()) {
      JpaEntityModelFactory.clear();
      return false;
    }
    generateForEntities(annotations, roundEnv);
    if (SpringForgeConfig.controllersFromDependencies && !dependencyControllersAdded) {
      dependencyControllersAdded = true;
      addDependencyControllers();
    }
    // Other processors (Lombok, QueryDSL) need the annotations this one sees when it supports "*"
    return !annotations.isEmpty() && !SpringForgeConfig.controllersFromDependencies;
  }

  private void generateForEntities(Set<? extends TypeElement> annotations, RoundEnvironment roundEnv) {
    if (annotations.isEmpty()) return;
    checkRepositoryInterfaces();

    JpaEntityModelFactory.setRoundEnv(roundEnv);
    var annotationTypes = Set.of(
        WithJpaRepository.class,
        WithService.class,
        GetOrCreate.class,
        GetOrCreates.class,
        WithRestController.class
    );
    Set<TypeElement> rootEntities = new HashSet<>();

    for (var annotation : annotationTypes) {
      for (var element : roundEnv.getElementsAnnotatedWith(annotation)) {
        if (element instanceof TypeElement type) {
          rootEntities.add(type);
        }
      }
    }
    var annotatedEntities = List.copyOf(rootEntities);
    expandEntityGraph(rootEntities, processingEnv);
    rootEntities.forEach(JpaEntityModelFactory::get);

    // Entities of other modules are modelled for the relations to them, but belong to the module that compiled them
    var jpaEntities = JpaEntityModelFactory.getAll().stream().filter(this::isCompiledHere).toList();

    jpaEntities.forEach(this::addFilter);
    jpaEntities.forEach(this::addRepository);
    jpaEntities.forEach(this::addService);
    if (SpringForgeConfig.generateControllers) {
      jpaEntities.forEach(this::addController);
    } else {
      addControllerIndex(annotatedEntities);
    }
  }

  /** A mistyped name in the configuration would otherwise only show as a missing repository method. */
  private void checkRepositoryInterfaces() {
    if (repositoryInterfacesChecked) return;
    repositoryInterfacesChecked = true;

    SpringForgeConfig.repositoryInterfaces.forEach((type, interfaces) -> Stream
        .concat(Stream.of(type), interfaces.stream())
        .filter(name -> !alreadyExists(name))
        .forEach(name -> LoggingUtils.error(
            processingEnv,
            null,
            "repository.interfaces in springforge.yml: " + name + " is not on the classpath"
        )));
  }

  private boolean isCompiledHere(JpaEntityModel model) {
    try {
      var file = processingEnv.getElementUtils().getFileObjectOf(model.getElement());
      return file == null || file.getKind() != JavaFileObject.Kind.CLASS;
    } catch (UnsupportedOperationException e) {
      return true; // not javac: fall back to skipping only what already exists
    }
  }

  private void addControllerIndex(List<TypeElement> entities) {
    var deferred = entities
        .stream()
        .map(JpaEntityModelFactory::get)
        .filter(model -> model.getRequirements().wantsController() && !alreadyExists(model.getControllerFqn()))
        .map(model -> model.getElement().getQualifiedName().toString())
        .sorted()
        .toList();
    if (!deferred.isEmpty()) tryWriteTo(ControllerIndex.generateFile(deferred));
  }

  private void addDependencyControllers() {
    var entities = ControllerIndex.read(processingEnv);
    if (entities.isEmpty()) {
      LoggingUtils.warn(
          processingEnv,
          null,
          "controller.fromDependencies is set, but no dependency was compiled with controller.generate: false"
      );
    }
    for (var entity : entities) {
      var model = JpaEntityModelFactory.get(entity);
      if (!alreadyExists(model.getServiceFqn())) {
        LoggingUtils.error(
            processingEnv,
            null,
            "Cannot generate " + model.getControllerName() + ": " + model.getServiceFqn() + " is not on the classpath. "
                + "Set the same repository, service and filter packages in springforge.yml as in the module of "
                + entity.getQualifiedName()
        );
        continue;
      }
      addController(model);
    }
  }

  /**
   * Expands the entity graph by following relationships defined on the root entities.
   * This ensures that related entities also have models generated if they are part of an endpoint.
   *
   * @param roots the set of initial entity type elements
   * @param env   the processing environment
   */
  void expandEntityGraph(Set<TypeElement> roots, ProcessingEnvironment env) {
    var result = new HashSet<TypeElement>();

    var queue = new ArrayDeque<>(roots);

    while (!queue.isEmpty()) {
      var entity = queue.poll();
      if (!result.add(entity)) continue;

      var relations = EndpointRelationResolver.resolve(entity, env);

      for (var rel : relations) {
        var related = rel.getTargetEntityModel() != null ? rel.getTargetEntityModel().getElement() : null;
        if (related != null) {
          queue.add(related);
        }
      }
    }

    roots.addAll(result);
  }


  private void addRepository(JpaEntityModel model) {
    if (!model.getRequirements().wantsRepository() || alreadyExists(model.getRepositoryFqn())) return;

    try {
      var file = RepositoryGenerator.generateFile(model);
      tryWriteTo(file);
    } catch (Exception e) {
      LoggingUtils.error(
          processingEnv,
          model.getElement(),
          "Failed to generate repository: " + e.getMessage() + Arrays.toString(e.getStackTrace())
      );
    }
  }

  private void addService(JpaEntityModel model) {
    if (!model.getRequirements().wantsService() || alreadyExists(model.getServiceFqn())) return;

    try {
      var file = ServiceGenerator.generateFile(model);
      tryWriteTo(file);
    } catch (Exception e) {
      LoggingUtils.error(
          processingEnv,
          model.getElement(),
          "Failed to generate service: " + e.getMessage() + Arrays.toString(e.getStackTrace())
      );
    }
  }

  private void addController(JpaEntityModel model) {
    if (!model.getRequirements().wantsController() || alreadyExists(model.getControllerFqn())) return;

    try {
      var file = ControllerGenerator.generateFile(model);
      tryWriteTo(file);
    } catch (Exception e) {
      LoggingUtils.error(
          processingEnv,
          model.getElement(),
          "Failed to generate controller: " + e.getMessage() + Arrays.toString(e.getStackTrace())
      );
    }
  }

  private void addFilter(JpaEntityModel model) {
    if (!model.wantsFilter() || alreadyExists(model.getFilterFqn())) return;

    try {
      var file = FilterGenerator.generateFile(model);
      tryWriteTo(file);
    } catch (Exception e) {
      LoggingUtils.error(
          processingEnv,
          model.getElement(),
          "Failed to generate filter: " + e.getMessage() + Arrays.toString(e.getStackTrace())
      );
    }
  }

  private boolean alreadyExists(String fqn) {
    return processingEnv.getElementUtils().getTypeElement(fqn) != null;
  }

  private void tryWriteTo(JavaFile file) {
    try {
      file.writeTo(processingEnv.getFiler());
    } catch (javax.annotation.processing.FilerException ignored) {
    } catch (Exception e) {
      LoggingUtils.error(processingEnv, null, e.getMessage());
    }
  }
}
