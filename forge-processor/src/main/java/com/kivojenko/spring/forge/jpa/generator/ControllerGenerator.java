package com.kivojenko.spring.forge.jpa.generator;

import static com.kivojenko.spring.forge.jpa.utils.ClassNameUtils.DELETE_MAPPING;
import static com.kivojenko.spring.forge.jpa.utils.ClassNameUtils.FORGE_ABSTRACT_CONTROLLER;
import static com.kivojenko.spring.forge.jpa.utils.ClassNameUtils.FORGE_CONTROLLER;
import static com.kivojenko.spring.forge.jpa.utils.ClassNameUtils.FORGE_READ_ONLY_CONTROLLER;
import static com.kivojenko.spring.forge.jpa.utils.ClassNameUtils.GET_MAPPING;
import static com.kivojenko.spring.forge.jpa.utils.ClassNameUtils.HTTP_STATUS;
import static com.kivojenko.spring.forge.jpa.utils.ClassNameUtils.JSON_VIEW;
import static com.kivojenko.spring.forge.jpa.utils.ClassNameUtils.LIST;
import static com.kivojenko.spring.forge.jpa.utils.ClassNameUtils.PAGE;
import static com.kivojenko.spring.forge.jpa.utils.ClassNameUtils.PAGEABLE;
import static com.kivojenko.spring.forge.jpa.utils.ClassNameUtils.PAGEABLE_DEFAULT;
import static com.kivojenko.spring.forge.jpa.utils.ClassNameUtils.PATCH_MAPPING;
import static com.kivojenko.spring.forge.jpa.utils.ClassNameUtils.PATH_VARIABLE;
import static com.kivojenko.spring.forge.jpa.utils.ClassNameUtils.PRE_AUTHORIZE;
import static com.kivojenko.spring.forge.jpa.utils.ClassNameUtils.POST_MAPPING;
import static com.kivojenko.spring.forge.jpa.utils.ClassNameUtils.PUT_MAPPING;
import static com.kivojenko.spring.forge.jpa.utils.ClassNameUtils.REQUEST_BODY;
import static com.kivojenko.spring.forge.jpa.utils.ClassNameUtils.REQUEST_MAPPING;
import static com.kivojenko.spring.forge.jpa.utils.ClassNameUtils.REQUEST_METHOD;
import static com.kivojenko.spring.forge.jpa.utils.ClassNameUtils.REQUEST_PARAM;
import static com.kivojenko.spring.forge.jpa.utils.ClassNameUtils.RESPONSE_STATUS;
import static com.kivojenko.spring.forge.jpa.utils.ClassNameUtils.REST_CONTROLLER;
import static com.kivojenko.spring.forge.jpa.utils.ClassNameUtils.SORT;
import static com.kivojenko.spring.forge.jpa.utils.ClassNameUtils.VALID;

import com.kivojenko.spring.forge.annotation.ListType;
import com.kivojenko.spring.forge.config.SpringForgeConfig;
import com.kivojenko.spring.forge.jpa.model.GetOrCreateModel;
import com.kivojenko.spring.forge.jpa.model.base.JpaEntityModel;
import com.kivojenko.spring.forge.jpa.model.relation.EndpointRelation;
import com.squareup.javapoet.AnnotationSpec;
import com.squareup.javapoet.ClassName;
import com.squareup.javapoet.CodeBlock;
import com.squareup.javapoet.JavaFile;
import com.squareup.javapoet.MethodSpec;
import com.squareup.javapoet.ParameterSpec;
import com.squareup.javapoet.ParameterizedTypeName;
import com.squareup.javapoet.TypeName;
import com.squareup.javapoet.TypeSpec;
import java.util.List;
import javax.lang.model.element.Modifier;

/**
 * Generator for Spring REST controllers.
 */
public final class ControllerGenerator {

  /**
   * Generates a {@link JavaFile} containing the REST controller for the given model.
   *
   * @param model the entity model
   * @return the generated Java file
   */
  public static JavaFile generateFile(JpaEntityModel model) {
    return JavaFile.builder(model.getPackages().controllerPackageName(), generate(model)).build();
  }

  /**
   * Generates the {@link TypeSpec} for the REST controller.
   *
   * @param model the entity model
   * @return the type specification
   */
  public static TypeSpec generate(JpaEntityModel model) {
    var readOnly = model.getRequirements().wantsReadOnlyController();
    var baseController = readOnly
        ? FORGE_READ_ONLY_CONTROLLER
        : model.isAbstract() ? FORGE_ABSTRACT_CONTROLLER : FORGE_CONTROLLER;
    var superClass = ParameterizedTypeName.get(
        baseController,
        model.getEntityType(),
        model.getJpaId().type(),
        model.getRepositoryType(),
        model.getServiceType()
    );
    var builder = TypeSpec.classBuilder(model.getControllerName()).addModifiers(Modifier.PUBLIC).superclass(superClass);

    var javadoc = CodeBlock
        .builder()
        .add("Generated REST controller for {@link $T}.\n", model.getEntityType())
        .add(readOnly
            ? "Provides read-only endpoints and read endpoints of custom relations.\n"
            : "Provides endpoints for standard CRUD operations and custom relations.\n")
        .build();
    builder.addJavadoc(javadoc);

    if (model.getRequirements().wantsAbstractController()) {
      builder.addModifiers(Modifier.ABSTRACT);
    } else {
      var mappingAnnotation = AnnotationSpec
          .builder(REQUEST_MAPPING)
          .addMember("value", "$S", model.getControllerPath())
          .build();
      builder.addAnnotation(REST_CONTROLLER).addAnnotation(mappingAnnotation);
    }

    if (model.getRequirements().controllerView() != null) {
      builder.addAnnotation(
          AnnotationSpec.builder(JSON_VIEW)
              .addMember("value", "$T.class", model.getRequirements().controllerView())
              .build()
      );
    }

    var getOrCreates = model.isAbstract() || readOnly ? List.<GetOrCreateModel>of() : GetOrCreateModel.resolve(model);
    for (var cfg : getOrCreates) {
      var mapping = AnnotationSpec.builder(POST_MAPPING).addMember("value", "$S", cfg.path());
      // Several get-or-creates may share a path; the request parameters tell them apart.
      if (getOrCreates.size() > 1) {
        var params = cfg.fields().stream().map(f -> CodeBlock.of("$S", f.fieldPath())).collect(CodeBlock.joining(", "));
        mapping.addMember("params", "{$L}", params);
      }

      var getOrCreateBuilder = MethodSpec
          .methodBuilder(cfg.getOrCreateMethodName())
          .addJavadoc("Retrieves an existing {@link $T} by $L or creates it if it does not exist.\n", model.getEntityType(), cfg.description());
      for (var field : cfg.fields()) {
        var requestParam = AnnotationSpec.builder(REQUEST_PARAM)
            .addMember("name", "$S", field.fieldPath())
            .build();
        getOrCreateBuilder
            .addJavadoc("@param $L the $L of the entity\n", field.paramName(), field.fieldPath())
            .addParameter(field.parameter().toBuilder().addAnnotation(requestParam).build());
      }
      getOrCreateBuilder
          .addJavadoc("@return the retrieved or newly created entity\n")
          .addModifiers(Modifier.PUBLIC)
          .addAnnotation(mapping.build())
          .returns(model.getEntityType())
          .addStatement("return service.$L($L)", cfg.getOrCreateMethodName(), cfg.arguments());
      if (model.getRequirements().effectiveDetailView() != null) {
        getOrCreateBuilder.addAnnotation(
            AnnotationSpec.builder(JSON_VIEW)
                .addMember("value", "$T.class", model.getRequirements().effectiveDetailView())
                .build()
        );
      }
      builder.addMethod(getOrCreateBuilder.build());
    }

    var sortValues = model.getRequirements().sort();
    var hasSort = sortValues != null && sortValues.length > 0;
    var findAllBuilder = MethodSpec
        .methodBuilder("findAll")
        .addModifiers(Modifier.PUBLIC)
        .addAnnotation(GET_MAPPING);
    String pagingArg;
    String resultNoun;
    if (model.getRequirements().listType() == ListType.LIST) {
      var sortParam = ParameterSpec.builder(SORT, "sort");
      if (hasSort) {
        sortParam.addAnnotation(EndpointRelation.buildSortDefaultAnnotation(sortValues));
      }
      findAllBuilder
          .addJavadoc("Retrieves a sorted list of all {@link $T} entities.\n", model.getEntityType())
          .addJavadoc("@param sort the sort criteria\n")
          .returns(ParameterizedTypeName.get(LIST, model.getEntityType()))
          .addParameter(sortParam.build());
      pagingArg = "sort";
      resultNoun = "a list";
    } else {
      var pageableAnnotation = AnnotationSpec
          .builder(PAGEABLE_DEFAULT)
          .addMember("size", "$L", SpringForgeConfig.getAllPageSize);
      if (hasSort) {
        EndpointRelation.applySortValues(pageableAnnotation, sortValues);
      }
      findAllBuilder
          .addJavadoc("Retrieves a paged result of all {@link $T} entities.\n", model.getEntityType())
          .addJavadoc("@param pageable the pagination information\n")
          .returns(ParameterizedTypeName.get(PAGE, model.getEntityType()))
          .addParameter(ParameterSpec.builder(PAGEABLE, "pageable").addAnnotation(pageableAnnotation.build()).build());
      pagingArg = "pageable";
      resultNoun = "a page";
    }

    if (model.getRequirements().effectiveListView() != null) {
      findAllBuilder.addAnnotation(
          AnnotationSpec.builder(JSON_VIEW)
              .addMember("value", "$T.class", model.getRequirements().effectiveListView())
              .build()
      );
    }

    var countBuilder = MethodSpec
        .methodBuilder("count")
        .addModifiers(Modifier.PUBLIC)
        .addAnnotation(AnnotationSpec.builder(GET_MAPPING).addMember("value", "$S", "/count").build())
        .returns(TypeName.LONG);

    if (model.wantsFilter()) {
      var filterParam = ParameterSpec.builder(model.getFilterType(), "filter")
          .addAnnotation(VALID)
          .build();
      countBuilder
          .addJavadoc("Counts {@link $T} entities matching the same filter criteria as {@code findAll}.\n", model.getEntityType())
          .addJavadoc("@param filter the filter criteria\n")
          .addJavadoc("@return the number of entities matching the filter criteria\n")
          .addParameter(filterParam)
          .addStatement("return service.count(filter)");
      findAllBuilder
          .addParameter(filterParam)
          .addJavadoc("@param filter the filter criteria\n")
          .addJavadoc("@return $L of entities matching the filter criteria\n", resultNoun)
          .addStatement("return service.findAll($L, filter)", pagingArg);
      builder.addMethod(findAllBuilder.build());
    } else {
      countBuilder
          .addJavadoc("Counts all {@link $T} entities.\n", model.getEntityType())
          .addJavadoc("@return the total number of entities\n")
          .addStatement("return service.count()");
      findAllBuilder
          .addJavadoc("@return $L of entities\n", resultNoun)
          .addStatement("return service.findAll($L)", pagingArg);
      builder.addMethod(findAllBuilder.build());
    }
    builder.addMethod(countBuilder.build());

    addStandardOverrides(builder, model);

    model.getEndpointRelations()
        .stream()
        .filter(r -> !readOnly || r.isReadEndpoint())
        .forEach(r -> r.addEndpoint(builder));

    applyAccess(builder, model, baseController == FORGE_CONTROLLER);

    return builder.build();
  }

  /**
   * Adds {@code @PreAuthorize} to every endpoint method: the read expression to {@code GET}/{@code HEAD}
   * mappings, the write expression to the others. When a write expression is set on a controller that
   * inherits {@code create} from {@code ForgeController}, {@code create} is overridden so it can carry it too.
   */
  private static void applyAccess(TypeSpec.Builder builder, JpaEntityModel model, boolean inheritsCreate) {
    var readAccess = model.getRequirements().readAccess();
    var writeAccess = model.getRequirements().writeAccess();
    if (readAccess == null && writeAccess == null) return;

    if (writeAccess != null && inheritsCreate) {
      builder.addMethod(
          MethodSpec
              .methodBuilder("create")
              .addAnnotation(POST_MAPPING)
              .addAnnotation(AnnotationSpec.builder(RESPONSE_STATUS).addMember("code", "$T.CREATED", HTTP_STATUS).build())
              .addModifiers(Modifier.PUBLIC)
              .addAnnotation(Override.class)
              .returns(model.getEntityType())
              .addParameter(ParameterSpec.builder(model.getEntityType(), "entity").addAnnotation(VALID).addAnnotation(REQUEST_BODY).build())
              .addStatement("return service.create(entity)")
              .build()
      );
    }

    var methods = builder.methodSpecs;
    for (int i = 0; i < methods.size(); i++) {
      var method = methods.get(i);
      var kind = endpointKind(method);
      if (kind == null) continue;
      var expression = kind ? readAccess : writeAccess;
      if (expression == null) continue;
      methods.set(i, method.toBuilder()
          .addAnnotation(AnnotationSpec.builder(PRE_AUTHORIZE).addMember("value", "$S", expression).build())
          .build());
    }
  }

  /** {@code true} for a read endpoint, {@code false} for a write endpoint, {@code null} if not an endpoint. */
  private static Boolean endpointKind(MethodSpec method) {
    for (var annotation : method.annotations) {
      var type = annotation.type;
      if (type.equals(GET_MAPPING)) return true;
      if (type.equals(POST_MAPPING) || type.equals(PUT_MAPPING) || type.equals(PATCH_MAPPING) || type.equals(DELETE_MAPPING)) {
        return false;
      }
      if (type.equals(REQUEST_MAPPING)) {
        var methodMember = annotation.members.get("method");
        if (methodMember == null) return null;
        var text = methodMember.toString();
        return text.contains("GET") || text.contains("HEAD")
            ? !(text.contains("POST") || text.contains("PUT") || text.contains("PATCH") || text.contains("DELETE"))
            : false;
      }
    }
    return null;
  }

  private static void addStandardOverrides(TypeSpec.Builder builder, JpaEntityModel model) {
    var idName = model.getJpaId().name();
    var idType = model.getJpaId().type();
    var entityType = model.getEntityType();
    // Only text can contain slashes; "{*id}" would hand any other type a "/5" it cannot be converted from.
    var allowSlashes = model.wantsAllowSlashes() && idType.equals(ClassName.get(String.class));
    var idPlaceholder = allowSlashes ? "{*" + idName + "}" : "{" + idName + "}";
    var idArgument = allowSlashes ? "idFromPath(" + idName + ")" : idName;

    // getById
    var getByIdBuilder = MethodSpec
        .methodBuilder("getById")
        .addAnnotation(AnnotationSpec.builder(GET_MAPPING).addMember("value", "$S", "/" + idPlaceholder).build())
        .addModifiers(Modifier.PUBLIC)
        .addAnnotation(Override.class)
        .returns(entityType)
        .addParameter(ParameterSpec.builder(idType, idName).addAnnotation(PATH_VARIABLE).build())
        .addStatement("return service.getById($L)", idArgument);
    if (model.getRequirements().effectiveDetailView() != null) {
      getByIdBuilder.addAnnotation(
          AnnotationSpec.builder(JSON_VIEW)
              .addMember("value", "$T.class", model.getRequirements().effectiveDetailView())
              .build()
      );
    }
    builder.addMethod(getByIdBuilder.build());

    // exists
    builder.addMethod(
        MethodSpec
            .methodBuilder("exists")
            .addAnnotation(
                AnnotationSpec
                    .builder(REQUEST_MAPPING)
                    .addMember("method", "$T.HEAD", REQUEST_METHOD)
                    .addMember("path", "$S", "/" + idPlaceholder)
                    .build()
            )
            .addModifiers(Modifier.PUBLIC)
            .addAnnotation(Override.class)
            .returns(TypeName.BOOLEAN)
            .addParameter(ParameterSpec.builder(idType, idName).addAnnotation(PATH_VARIABLE).build())
            .addStatement("return service.exists($L)", idArgument)
            .build()
    );

    if (model.getRequirements().wantsReadOnlyController()) {
      return;
    }

    // update
    var updateBuilder = MethodSpec
        .methodBuilder("update")
        .addAnnotation(AnnotationSpec.builder(PUT_MAPPING).addMember("value", "$S", "/" + idPlaceholder).build())
        .addAnnotation(AnnotationSpec.builder(RESPONSE_STATUS).addMember("code", "$T.CREATED", HTTP_STATUS).build())
        .addModifiers(Modifier.PUBLIC)
        .addAnnotation(Override.class)
        .returns(entityType)
        .addParameter(ParameterSpec.builder(idType, idName).addAnnotation(PATH_VARIABLE).build())
        .addParameter(ParameterSpec.builder(entityType, "entity").addAnnotation(VALID).addAnnotation(REQUEST_BODY).build())
        .addStatement("return service.update($L, entity)", idArgument);
    if (model.getRequirements().effectiveDetailView() != null) {
      updateBuilder.addAnnotation(
          AnnotationSpec.builder(JSON_VIEW)
              .addMember("value", "$T.class", model.getRequirements().effectiveDetailView())
              .build()
      );
    }
    builder.addMethod(updateBuilder.build());

    // patch
    var patchBuilder = MethodSpec
        .methodBuilder("patch")
        .addAnnotation(AnnotationSpec.builder(PATCH_MAPPING).addMember("value", "$S", "/" + idPlaceholder).build())
        .addModifiers(Modifier.PUBLIC)
        .addAnnotation(Override.class)
        .returns(entityType)
        .addParameter(ParameterSpec.builder(idType, idName).addAnnotation(PATH_VARIABLE).build())
        .addParameter(ParameterSpec.builder(ParameterizedTypeName.get(java.util.Map.class, String.class, Object.class), "fields").addAnnotation(REQUEST_BODY).build())
        .addStatement("return service.patch($L, fields)", idArgument);
    if (model.getRequirements().effectiveDetailView() != null) {
      patchBuilder.addAnnotation(
          AnnotationSpec.builder(JSON_VIEW)
              .addMember("value", "$T.class", model.getRequirements().effectiveDetailView())
              .build()
      );
    }
    builder.addMethod(patchBuilder.build());

    // delete
    builder.addMethod(
        MethodSpec
            .methodBuilder("delete")
            .addAnnotation(AnnotationSpec.builder(DELETE_MAPPING).addMember("value", "$S", "/" + idPlaceholder).build())
            .addAnnotation(
                AnnotationSpec
                    .builder(RESPONSE_STATUS)
                    .addMember("code", "$T.NO_CONTENT", HTTP_STATUS)
                    .build()
            )
            .addModifiers(Modifier.PUBLIC)
            .addAnnotation(Override.class)
            .returns(TypeName.VOID)
            .addParameter(ParameterSpec.builder(idType, idName).addAnnotation(PATH_VARIABLE).build())
            .addStatement("service.deleteById($L)", idArgument)
            .build()
    );
  }
}
