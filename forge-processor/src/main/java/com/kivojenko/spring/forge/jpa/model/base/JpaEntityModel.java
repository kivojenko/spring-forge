package com.kivojenko.spring.forge.jpa.model.base;

import com.kivojenko.spring.forge.annotation.filter.StringMatchMode;
import com.kivojenko.spring.forge.annotation.filter.FamilyMatchMode;
import com.kivojenko.spring.forge.jpa.factory.EndpointRelationResolver;
import com.kivojenko.spring.forge.jpa.factory.FilterFieldModelFactory;
import com.kivojenko.spring.forge.jpa.model.FilterFieldModel;
import com.kivojenko.spring.forge.jpa.model.FilterSearchFieldModel;
import com.kivojenko.spring.forge.jpa.model.CollectionKeyPath;
import com.kivojenko.spring.forge.jpa.model.GetOrCreateModel;
import com.kivojenko.spring.forge.jpa.model.relation.EndpointRelation;
import com.kivojenko.spring.forge.jpa.utils.StringUtils;
import com.squareup.javapoet.ClassName;
import com.squareup.javapoet.CodeBlock;
import com.squareup.javapoet.MethodSpec;
import com.squareup.javapoet.TypeName;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.MappedSuperclass;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.RequiredArgsConstructor;

import javax.annotation.processing.ProcessingEnvironment;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.Modifier;
import javax.lang.model.element.TypeElement;
import javax.lang.model.type.DeclaredType;
import javax.lang.model.type.TypeKind;
import javax.lang.model.type.TypeMirror;
import java.util.List;

import static com.kivojenko.spring.forge.jpa.generator.FilterGenerator.BUILDER_VAR_NAME;
import static com.kivojenko.spring.forge.jpa.generator.FilterGenerator.ENTITY_VAR_NAME;
import static com.kivojenko.spring.forge.jpa.model.base.JpaEntityPackageNames.resolvePackageNames;
import static com.kivojenko.spring.forge.jpa.model.base.JpaEntityRequirements.resolveRequirements;
import static com.kivojenko.spring.forge.jpa.model.base.JpaId.resolveId;
import static com.kivojenko.spring.forge.jpa.utils.ClassNameUtils.BOOLEAN_BUILDER;
import static com.kivojenko.spring.forge.jpa.utils.ClassNameUtils.BOOLEAN_TYPES;
import static com.kivojenko.spring.forge.jpa.utils.StringUtils.pluralize;
import static java.beans.Introspector.decapitalize;

/**
 * Represents a JPA entity model with information needed for code generation.
 *
 */
@Getter
@RequiredArgsConstructor
public final class JpaEntityModel {
    private final ProcessingEnvironment env;
    private final TypeElement element;

    @Getter(lazy = true)
    private final ClassName entityType = ClassName.get(getElement());

    @Getter(lazy = true)
    private final TypeName entityPathType = resolveEntityPathType();

    @Getter(lazy = true)
    private final JpaId jpaId = resolveId(getElement());
    @Getter(lazy = true)
    private final JpaEntityPackageNames packages = resolvePackageNames(getElement(), env);
    @Getter(lazy = true)
    private final JpaEntityRequirements requirements = resolveRequirements(getElement(), env);

    @Getter(lazy = true)
    private final String repositoryName = getElement().getSimpleName() + "ForgeRepository";
    @Getter(lazy = true)
    private final String repositoryFqn = getPackages().repositoryPackageName() + "." + getRepositoryName();
    @Getter(lazy = true)
    private final ClassName repositoryType = ClassName.get(getPackages().repositoryPackageName(), getRepositoryName());

    @Getter(lazy = true)
    private final String serviceName = getEntityType().simpleName() + "ForgeService";
    @Getter(lazy = true)
    private final String serviceFqn = getPackages().servicePackageName() + "." + getServiceName();
    @Getter(lazy = true)
    private final ClassName serviceType = ClassName.get(getPackages().servicePackageName(), getServiceName());

    @Getter(lazy = true)
    private final String controllerName = getEntityType().simpleName() + "ForgeController";
    @Getter(lazy = true)
    private final String controllerFqn = getPackages().controllerPackageName() + "." + controllerName;
    @Getter(lazy = true)
    private final String controllerPath = controllerPath();

    @Getter(lazy = true)
    private final String filterName = getElement().getSimpleName() + "ForgeFilter";
    @Getter(lazy = true)
    private final String filterFqn = getPackages().filterPackageName() + "." + getFilterName();
    @Getter(lazy = true)
    private final ClassName filterType = ClassName.get(getPackages().filterPackageName(), getFilterName());
    @Getter(lazy = true)
    private final String filterFieldName = pluralize(decapitalize(getElement().getSimpleName().toString()));

    @Getter(lazy = true)
    private final List<FilterFieldModel> filterableFields = FilterFieldModelFactory.resolve(getElement(), env);

    @Getter(lazy = true)
    private final List<FilterFieldModel> allFilterableFields = FilterFieldModelFactory.resolveAll(getElement(), env);

    @Getter(lazy = true)
    private final List<FilterSearchFieldModel> searchFields = FilterFieldModelFactory.resolveSearchFields(getElement(), env);

    @Getter(lazy = true)
    private final List<String> searchFieldNames = getSearchFields().stream().map(FilterSearchFieldModel::getName).distinct().toList();

    @Getter(lazy = true)
    private final Map<String, FamilyMatchMode> filterFamilyModes =
            FilterFieldModelFactory.resolveFamilyModes(getElement());

    @Getter(lazy = true)
    private final List<EndpointRelation> endpointRelations = EndpointRelationResolver.resolve(getElement(), env);

    @Getter(lazy = true)
    private final String getterName = StringUtils.getterName(getJpaId().name());
    @Getter(lazy = true)
    private final String setterName = StringUtils.setterName(getJpaId().name());


    private String controllerPath() {
        var annotation = getRequirements().controllerAnnotation();
        if (annotation != null && !annotation.path().isEmpty()) return annotation.path();

        return pluralize(getEntityType().simpleName());
    }

    public MethodSpec setIdMethod() {
        return MethodSpec
                .methodBuilder("setId")
                .addJavadoc("Sets the ID of the given {@link $T} entity.\n", getEntityType())
                .addJavadoc("@param entity the entity to update\n")
                .addJavadoc("@param id the new ID\n")
                .addAnnotation(Override.class)
                .addModifiers(Modifier.PROTECTED)
                .returns(TypeName.VOID)
                .addParameter(getEntityType(), "entity")
                .addParameter(getJpaId().type(), "id")
                .addStatement("entity.$L(id)", StringUtils.setterName(getJpaId().name()))
                .build();
    }

  /**
     * Builds a {@code create(<fieldType> <fieldName>)} factory method using builder/setter/ctor paths for the given field.
     */
    public MethodSpec createMethodForField(String fieldName) {
        return createMethodForField(fieldName, "create");
    }

    /**
     * Builds a {@code <methodName>(...)} factory method that sets every given key field.
     * A single field keeps the builder/setter/ctor paths of {@link #createMethodForField(String, String)};
     * several fields are set through the builder where it exposes them and through setters otherwise.
     * A collection key adds its value to the collection once the entity is built, initializing the collection
     * and the {@code @Embedded} objects leading to it when they are {@code null}.
     */
    public MethodSpec createMethodForFields(List<GetOrCreateModel.KeyField> fields, String methodName) {
        if (fields.size() == 1 && !fields.getFirst().isCollection()) {
            return createMethodForField(fields.getFirst().fieldPath(), methodName);
        }

        var builderAssignments = new ArrayList<CodeBlock>();
        var setterAssignments = new ArrayList<CodeBlock>();
        var collectionAdditions = new ArrayList<CodeBlock>();
        var initialized = new HashSet<String>();
        var method = MethodSpec
                .methodBuilder(methodName)
                .addJavadoc("Creates a new instance of {@link $T} with the given key fields.\n", getEntityType());

        for (var field : fields) {
            var path = field.fieldPath();
            if (field.isCollection()) {
                method.addJavadoc("@param $L the value added to the $L of the entity\n", field.paramName(), path);
                method.addParameter(field.parameter());
                collectionAdditions.addAll(collectionAddition(field, initialized));
                continue;
            }
            String target;
            CodeBlock value;
            if (path.contains(".")) {
                target = path.split("\\.")[0];
                value = relationValue(path, field.paramName());
            } else {
                target = path;
                value = CodeBlock.of("$L", field.paramName());
            }

            method.addJavadoc("@param $L the $L of the entity\n", field.paramName(), path);
            method.addParameter(field.parameter());
            if (hasBuilder() && builderHasSetter(target)) {
                builderAssignments.add(CodeBlock.of(".$L($L)", target, value));
            } else {
                setterAssignments.add(CodeBlock.of("entity.$L($L)", StringUtils.setterName(target), value));
            }
        }

        method.addJavadoc("@return the newly created entity\n")
                .addModifiers(Modifier.PROTECTED)
                .returns(getEntityType());

        if (hasBuilder()) {
            var build = CodeBlock.of("$T.builder()$L.build()", getEntityType(), CodeBlock.join(builderAssignments, ""));
            if (setterAssignments.isEmpty() && collectionAdditions.isEmpty()) return method.addStatement("return $L", build).build();
            method.addStatement("var entity = $L", build);
        } else if (hasEmptyCtor()) {
            method.addStatement("var entity = new $T()", getEntityType());
        } else {
            throw new IllegalStateException("Cannot generate " + methodName + "(..) for fields " +
                    fields.stream().map(GetOrCreateModel.KeyField::fieldPath).toList() + " on " + getElement().getSimpleName() +
                    ": a builder or an empty constructor is required");
        }
        setterAssignments.forEach(method::addStatement);
        collectionAdditions.forEach(method::addStatement);
        return method.addStatement("return entity").build();
    }

    /**
     * The statements adding the value of a collection key to the entity being created, e.g.
     * {@code entity.getNumberReferences().getCasNumbers().add(getOrCreateCas(number))}, preceded by the
     * initialization of the {@code null} holders and collection; {@code initialized} keeps paths already initialized
     * by an earlier key of the same method.
     */
    private List<CodeBlock> collectionAddition(GetOrCreateModel.KeyField field, Set<String> initialized) {
        var collection = field.collection();
        var statements = new ArrayList<CodeBlock>();
        var owner = CodeBlock.of("entity");
        var path = "";
        for (int i = 0; i < collection.holders().size(); i++) {
            var holder = collection.holders().get(i);
            path += "." + holder;
            if (initialized.add(path)) {
                statements.add(CodeBlock.of("if ($L.$L() == null) $L.$L($L)", owner, StringUtils.getterName(holder),
                        owner, StringUtils.setterName(holder), instantiate(collection.holderTypes().get(i))));
            }
            owner = CodeBlock.of("$L.$L()", owner, StringUtils.getterName(holder));
        }

        var collectionField = collection.collectionField();
        if (initialized.add(path + "." + collectionField)) {
            statements.add(CodeBlock.of("if ($L.$L() == null) $L.$L(new $T<>())", owner, StringUtils.getterName(collectionField),
                    owner, StringUtils.setterName(collectionField), collection.collectionImplementation(env)));
        }

        CodeBlock value;
        if (!collection.hasEntityElements()) {
            value = CodeBlock.of("$L", field.paramName());
        } else if (collection.elementModel().isIdGenerated()) {
            value = CodeBlock.of("entityManager.getReference($T.class, $L)", collection.elementModel().getEntityType(), field.paramName());
        } else {
            value = CodeBlock.of("$L($L)", elementGetOrCreateMethodName(collection.elementModel()), field.paramName());
        }
        statements.add(CodeBlock.of("$L.$L().add($L)", owner, StringUtils.getterName(collectionField), value));
        return statements;
    }

    /** The expression creating an empty instance of an {@code @Embedded} type: its no-arg constructor or its builder. */
    private static CodeBlock instantiate(TypeElement type) {
        var noArgsAnnotation = type.getAnnotation(NoArgsConstructor.class);
        var hasPublicNoArgs = (noArgsAnnotation != null && noArgsAnnotation.access() == AccessLevel.PUBLIC) || type
                .getEnclosedElements()
                .stream()
                .filter(e -> e.getKind() == ElementKind.CONSTRUCTOR)
                .map(ExecutableElement.class::cast)
                .anyMatch(c -> c.getParameters().isEmpty() && c.getModifiers().contains(Modifier.PUBLIC));
        if (hasPublicNoArgs) return CodeBlock.of("new $T()", ClassName.get(type));
        if (type.getAnnotation(Builder.class) != null) return CodeBlock.of("$T.builder().build()", ClassName.get(type));
        throw new IllegalStateException("Cannot instantiate " + type.getSimpleName() + " for a @GetOrCreate collection key: "
                + "a public no-arg constructor or a builder is required");
    }

    /**
     * Builds a {@code <methodName>(<fieldType> <fieldName>)} factory method using builder/setter/ctor paths for the given field.
     */
    public MethodSpec createMethodForField(String fieldName, String methodName) {
        // Support nested path like "country.code" (relation.id)
        if (fieldName != null && fieldName.contains(".")) {
            var relationField = fieldName.split("\\.")[0];
            var idType = resolveRelationIdTarget(fieldName).getJpaId().type();
            return createViaRelationId(methodName, relationField, idType, relationValue(fieldName, relationField + "Id"));
        }

        var typeMirror = findFieldTypeMirror(fieldName);
        if (typeMirror == null) {
            throw new IllegalStateException("Cannot find field '" + fieldName + "' on " + getElement().getSimpleName());
        }
        var typeName = TypeName.get(typeMirror);

        if (hasBuilder()) {
            if (builderHasSetter(fieldName)) return createViaBuilder(methodName, fieldName, typeName);
            return createViaBuilderAndSetter(methodName, fieldName, typeName);
        }

        if (hasEmptyCtor()) return createViaEmptyCtorAndSetter(methodName, fieldName, typeName);
        if (hasCtorWithSingleParam(typeMirror)) return createViaCtor(methodName, fieldName, typeName);

        throw new IllegalStateException("Cannot generate create(..) for field '" + fieldName + "' on " + getElement().getSimpleName());
    }

    /**
     * The expression linking the relation of a nested key path to the entity being created: the related entity
     * fetched or created by its ID, or a plain reference when the related ID is database-generated.
     */
    private CodeBlock relationValue(String path, String paramName) {
        var relationModel = resolveRelationIdTarget(path);
        if (relationModel.isIdGenerated()) {
            return CodeBlock.of("entityManager.getReference($T.class, $L)", relationModel.getEntityType(), paramName);
        }
        return CodeBlock.of("$L($L)", relationGetOrCreateMethodName(path), paramName);
    }

    private static String relationGetOrCreateMethodName(String path) {
        return "getOrCreate" + StringUtils.capitalize(path.split("\\.")[0]);
    }

    private static String elementGetOrCreateMethodName(JpaEntityModel elementModel) {
        return "getOrCreate" + elementModel.getEntityType().simpleName();
    }

    /**
     * Builds the helpers that fetch or create the related entities of the given key fields by their ID,
     * one per relation, so that get-or-create also creates a missing related entity.
     * Relations whose ID is database-generated are linked by reference and get no helper.
     * Collection keys over entities get one helper per element type, e.g. {@code getOrCreateCas}.
     */
    public List<MethodSpec> relationGetOrCreateMethods(List<GetOrCreateModel.KeyField> fields) {
        var methods = new ArrayList<MethodSpec>();
        for (var field : fields) {
            var path = field.fieldPath();
            if (field.isCollection()) {
                var elementModel = field.collection().elementModel();
                if (elementModel == null || elementModel.isIdGenerated()) continue;
                var elementName = elementModel.getEntityType().simpleName();
                methods.addAll(getOrCreateByIdMethods(elementModel, elementGetOrCreateMethodName(elementModel), "new" + elementName,
                        "a " + elementName + " element"));
                continue;
            }
            if (!path.contains(".")) continue;
            var relationModel = resolveRelationIdTarget(path);
            if (relationModel.isIdGenerated()) continue;

            var relationField = path.split("\\.")[0];
            methods.addAll(getOrCreateByIdMethods(relationModel, relationGetOrCreateMethodName(path),
                    "new" + StringUtils.capitalize(relationField), relationField));
        }
        return methods;
    }

    private static List<MethodSpec> getOrCreateByIdMethods(JpaEntityModel relationModel, String getOrCreateName, String newMethodName, String description) {
        var relationType = relationModel.getEntityType();
        var idName = relationModel.getJpaId().name();
        return List.of(
            relationModel.createMethodForField(idName, newMethodName),
            MethodSpec
                    .methodBuilder(getOrCreateName)
                    .addJavadoc("Retrieves the {@link $T} with the given ID or creates it if it does not exist.\n", relationType)
                    .addJavadoc("@param $L the ID of $L\n", idName, description)
                    .addJavadoc("@return the retrieved or newly created related entity\n")
                    .addModifiers(Modifier.PROTECTED)
                    .returns(relationType)
                    .addParameter(relationModel.getJpaId().type(), idName)
                    .addStatement("var existing = entityManager.find($T.class, $L)", relationType, idName)
                    .beginControlFlow("if (existing != null)")
                    .addStatement("return existing")
                    .endControlFlow()
                    .addStatement("var created = $L($L)", newMethodName, idName)
                    .addStatement("entityManager.persist(created)")
                    .addStatement("return created")
                    .build());
    }

    /**
     * Resolves a key path going through a collection.
     *
     * @param path the key path, e.g. {@code numberReferences.casNumbers.number}
     * @return the resolved path, or {@code null} when the path is single-valued
     */
    public CollectionKeyPath resolveCollectionKeyPath(String path) {
        return CollectionKeyPath.resolve(env, getElement(), path);
    }

    /** @return whether the ID of this entity is assigned by the database ({@link GeneratedValue}) */
    public boolean isIdGenerated() {
        var idField = findFieldInHierarchy(getElement(), getJpaId().name());
        return idField != null && idField.getAnnotation(GeneratedValue.class) != null;
    }

    /**
     * Resolves the related entity of a nested key path such as {@code country.code}; the path must end at the relation's ID.
     */
    private JpaEntityModel resolveRelationIdTarget(String fieldName) {
        var parts = fieldName.split("\\.");
        if (parts.length < 2) {
            throw new IllegalStateException("Invalid nested field path: " + fieldName);
        }
        var relationField = parts[0];
        var idField = parts[parts.length - 1];

        // Resolve relation type
        var relationVar = findFieldInHierarchy(getElement(), relationField);
        if (relationVar == null) {
            throw new IllegalStateException("Cannot find relation field '" + relationField + "' on " + getElement().getSimpleName());
        }
        if (!(relationVar.asType() instanceof DeclaredType declared)) {
            throw new IllegalStateException("Field '" + relationField + "' is not an entity type on " + getElement().getSimpleName());
        }
        var relationEl = (TypeElement) declared.asElement();
        var relationModel = com.kivojenko.spring.forge.jpa.factory.JpaEntityModelFactory.get(relationEl);
        if (relationModel == null) {
            throw new IllegalStateException("Cannot resolve model for relation '" + relationField + "'");
        }

        // Ensure we target the relation's ID field
        var expectedId = relationModel.getJpaId().name();
        if (!expectedId.equals(idField)) {
            throw new IllegalStateException("Nested get-or-create currently supports relation ID only: expected '" + relationField + "." + expectedId + "' but got '" + fieldName + "'");
        }
        return relationModel;
    }

    private MethodSpec createViaCtor(String methodName, String fieldName, TypeName fieldType) {
        return MethodSpec
                .methodBuilder(methodName)
                .addJavadoc("Creates a new instance of {@link $T} with the given $L using the constructor.\n", getEntityType(), fieldName)
                .addJavadoc("@param $L the $L of the entity\n", fieldName, fieldName)
                .addJavadoc("@return the newly created entity\n")
                .addModifiers(Modifier.PROTECTED)
                .returns(getEntityType())
                .addParameter(fieldType, fieldName)
                .addStatement("return new $T($L)", getEntityType(), fieldName)
                .build();
    }

    private MethodSpec createViaBuilder(String methodName, String fieldName, TypeName fieldType) {
        return MethodSpec
                .methodBuilder(methodName)
                .addJavadoc("Creates a new instance of {@link $T} with the given $L using the builder.\n", getEntityType(), fieldName)
                .addJavadoc("@param $L the $L of the entity\n", fieldName, fieldName)
                .addJavadoc("@return the newly created entity\n")
                .addModifiers(Modifier.PROTECTED)
                .returns(getEntityType())
                .addParameter(fieldType, fieldName)
                .addStatement("return $T.builder().$L($L).build()", getEntityType(), fieldName, fieldName)
                .build();
    }

    private MethodSpec createViaEmptyCtorAndSetter(String methodName, String fieldName, TypeName fieldType) {
        return MethodSpec
                .methodBuilder(methodName)
                .addJavadoc("Creates a new instance of {@link $T} with the given $L using the empty constructor and a setter.\n", getEntityType(), fieldName)
                .addJavadoc("@param $L the $L of the entity\n", fieldName, fieldName)
                .addJavadoc("@return the newly created entity\n")
                .addModifiers(Modifier.PROTECTED)
                .returns(getEntityType())
                .addParameter(fieldType, fieldName)
                .addStatement("var entity = new $T()", getEntityType())
                .addStatement("entity.$L($L)", StringUtils.setterName(fieldName), fieldName)
                .addStatement("return entity")
                .build();
    }

    private MethodSpec createViaBuilderAndSetter(String methodName, String fieldName, TypeName fieldType) {
        return MethodSpec
                .methodBuilder(methodName)
                .addJavadoc("Creates a new instance of {@link $T} with the given $L using the builder and a setter.\n", getEntityType(), fieldName)
                .addJavadoc("@param $L the $L of the entity\n", fieldName, fieldName)
                .addJavadoc("@return the newly created entity\n")
                .addModifiers(Modifier.PROTECTED)
                .returns(getEntityType())
                .addParameter(fieldType, fieldName)
                .addStatement("var entity = $T.builder().build()", getEntityType())
                .addStatement("entity.$L($L)", StringUtils.setterName(fieldName), fieldName)
                .addStatement("return entity")
                .build();
    }

    private boolean hasCtorWithSingleParam(TypeMirror paramType) {
        return getElement()
                .getEnclosedElements()
                .stream()
                .filter(e -> e.getKind() == ElementKind.CONSTRUCTOR)
                .map(ExecutableElement.class::cast)
                .anyMatch(c -> c.getParameters().size() == 1 && env.getTypeUtils().isSameType(c.getParameters().getFirst().asType(), paramType));
    }

    private boolean hasEmptyCtor() {
        return getElement()
                .getEnclosedElements()
                .stream()
                .filter(e -> e.getKind() == ElementKind.CONSTRUCTOR)
                .map(ExecutableElement.class::cast)
                .anyMatch(c -> c.getParameters().isEmpty());
    }

    private boolean builderHasSetter(String fieldName) {
        return getElement()
                .getEnclosedElements()
                .stream()
                .filter(c -> c.getKind() == ElementKind.FIELD)
                .anyMatch(c -> c.getSimpleName().contentEquals(fieldName));
    }

    private TypeMirror findFieldTypeMirror(String fieldName) {
        if (fieldName != null && fieldName.contains(".")) {
            return resolveNestedFieldTypeMirror(fieldName);
        }
        var varEl = findFieldInHierarchy(getElement(), fieldName);
        return varEl != null ? varEl.asType() : null;
    }

    private TypeMirror resolveNestedFieldTypeMirror(String path) {
        var parts = path.split("\\.");
        TypeElement current = getElement();
        for (int i = 0; i < parts.length; i++) {
            var segment = parts[i];
            var varEl = findFieldInHierarchy(current, segment);
            if (varEl == null) {
                throw new IllegalStateException("Cannot find field '" + segment + "' on " + current.getSimpleName());
            }
            var type = varEl.asType();
            if (i == parts.length - 1) {
                return type; // last segment type
            }
            if (type.getKind() != TypeKind.DECLARED) {
                throw new IllegalStateException("Intermediate segment '" + segment + "' is not a declared type on " + current.getSimpleName());
            }
            current = (TypeElement) ((DeclaredType) type).asElement();
        }
        return null;
    }

    private javax.lang.model.element.VariableElement findFieldInHierarchy(TypeElement typeElement, String fieldName) {
        TypeElement current = typeElement;
        while (current != null) {
            var match = current.getEnclosedElements()
                    .stream()
                    .filter(e -> e.getKind() == ElementKind.FIELD && e.getSimpleName().contentEquals(fieldName))
                    .findFirst();
            if (match.isPresent()) {
                return (javax.lang.model.element.VariableElement) match.get();
            }
            var superType = current.getSuperclass();
            if (superType.getKind() == TypeKind.DECLARED) {
                current = (TypeElement) ((DeclaredType) superType).asElement();
            } else {
                current = null;
            }
        }
        return null;
    }

    public TypeName resolveFieldTypeName(String fieldName) {
        var tm = findFieldTypeMirror(fieldName);
        if (tm == null) {
            throw new IllegalStateException("Cannot find field '" + fieldName + "' on " + getElement().getSimpleName());
        }
        return TypeName.get(tm);
    }

    private MethodSpec createViaRelationId(String methodName, String relationField, TypeName idType, CodeBlock value) {
        // create(<ID> relationId)
        var param = com.squareup.javapoet.ParameterSpec.builder(idType, relationField + "Id").build();

        if (hasBuilder()) {
            if (builderHasSetter(relationField)) {
                return MethodSpec
                        .methodBuilder(methodName)
                        .addJavadoc("Creates a new instance of {@link $T} linking '$L' by its ID.\n", getEntityType(), relationField)
                        .addJavadoc("@param $L the ID of $L\n", param.name, relationField)
                        .addJavadoc("@return the newly created entity\n")
                        .addModifiers(Modifier.PROTECTED)
                        .returns(getEntityType())
                        .addParameter(param)
                        .addStatement("return $T.builder().$L($L).build()", getEntityType(), relationField, value)
                        .build();
            }
            // builder exists but no direct setter on builder -> builder + setter
            return MethodSpec
                    .methodBuilder(methodName)
                    .addJavadoc("Creates a new instance of {@link $T} linking '$L' by its ID.\n", getEntityType(), relationField)
                    .addJavadoc("@param $L the ID of $L\n", param.name, relationField)
                    .addJavadoc("@return the newly created entity\n")
                    .addModifiers(Modifier.PROTECTED)
                    .returns(getEntityType())
                    .addParameter(param)
                    .addStatement("var entity = $T.builder().build()", getEntityType())
                    .addStatement("entity.$L($L)", StringUtils.setterName(relationField), value)
                    .addStatement("return entity")
                    .build();
        }

        if (hasEmptyCtor()) {
            return MethodSpec
                    .methodBuilder(methodName)
                    .addJavadoc("Creates a new instance of {@link $T} linking '$L' by its ID.\n", getEntityType(), relationField)
                    .addJavadoc("@param $L the ID of $L\n", param.name, relationField)
                    .addJavadoc("@return the newly created entity\n")
                    .addModifiers(Modifier.PROTECTED)
                    .returns(getEntityType())
                    .addParameter(param)
                    .addStatement("var entity = new $T()", getEntityType())
                    .addStatement("entity.$L($L)", StringUtils.setterName(relationField), value)
                    .addStatement("return entity")
                    .build();
        }

        throw new IllegalStateException("Cannot generate create(..) for nested relation '" + relationField + "' on " + getElement().getSimpleName());
    }

    private boolean hasBuilder() {
        return hasBuilderFactory() ||
                getElement().getAnnotation(Builder.class) != null ||
                getElement().getAnnotation(MappedSuperclass.class) != null;
    }

    private boolean hasBuilderFactory() {
        return getElement()
                .getEnclosedElements()
                .stream()
                .filter(e -> e.getKind() == ElementKind.METHOD)
                .map(ExecutableElement.class::cast)
                .filter(m -> m.getModifiers().contains(Modifier.STATIC))
                .anyMatch(m -> m.getSimpleName().contentEquals("builder"));
    }

    public boolean wantsFilter() {
        return !getFilterableFields().isEmpty() || !getSearchFields().isEmpty();
    }

    public boolean isAbstract() {
        return getElement().getModifiers().contains(Modifier.ABSTRACT);
    }

    public boolean wantsAllowSlashes() {
        return getRequirements().wantsAllowSlashes();
    }

    private ClassName resolveEntityPathType() {
        return ClassName.get(
                env.getElementUtils().getPackageOf(element).getQualifiedName().toString(),
                "Q" + element.getSimpleName()
        );
    }

    public MethodSpec toPredicateMethod() {
        var builder = MethodSpec
                .methodBuilder("toPredicate")
                .addJavadoc("Converts the filter criteria into a QueryDSL {@link $T}.\n", BOOLEAN_BUILDER)
                .addJavadoc("@return the predicate representing the filter criteria\n")
                .addModifiers(Modifier.PUBLIC)
                .returns(BOOLEAN_BUILDER)
                .addStatement("var $L = new $T()", BUILDER_VAR_NAME, BOOLEAN_BUILDER)
                .addStatement(
                        "var $L = $T.$L",
                        ENTITY_VAR_NAME,
                        getEntityPathType(),
                        StringUtils.decapitalize(getEntityType().simpleName())
                );

        // Group all filterable mappings by exposed name to allow OR-combining duplicates
        var groups = new LinkedHashMap<String, List<FilterFieldModel>>();
        for (var f : getAllFilterableFields()) {
            groups.computeIfAbsent(f.getName(), k -> new ArrayList<>()).add(f);
        }

        // Group by family — members of one family are OR-ed together, the family as a whole AND-ed in
        var families = new LinkedHashMap<String, List<FilterFieldModel>>();
        for (var f : getFilterableFields()) {
            if (!f.getFamily().isEmpty()) {
                families.computeIfAbsent(f.getFamily(), k -> new ArrayList<>()).add(f);
            }
        }

        var emittedFamilies = new HashSet<String>();
        for (var field : getFilterableFields()) {
            var family = field.getFamily();
            var members = families.get(family);
            var mode = members == null ? null : familyMode(family);

            // Ungrouped, or a lone member of a family that adds nothing to it — an EXISTS family still
            // contributes its presence check, so it is emitted even with a single member
            if (members == null || members.size() <= 1 && mode != FamilyMatchMode.EXISTS) {
                addFieldFiltering(builder, field, groups, BUILDER_VAR_NAME, FilterFieldModel.AND);
                continue;
            }
            // The whole family is emitted at the position of its first member
            if (!emittedFamilies.add(family)) {
                continue;
            }

            var sink = familyBuilderName(family);
            builder.addStatement("var $L = new $T()", sink, BOOLEAN_BUILDER);
            if (mode == FamilyMatchMode.EXISTS) {
                addFamilyPresence(builder, sink, members);
            }
            var combinator = mode == FamilyMatchMode.OR ? FilterFieldModel.OR : FilterFieldModel.AND;
            for (var member : members) {
                addFieldFiltering(builder, member, groups, sink, combinator);
            }
            builder.beginControlFlow("if ($L.hasValue())", sink);
            builder.addStatement("$L.and($L)", BUILDER_VAR_NAME, sink);
            builder.endControlFlow();
        }

        // Search fields: for each search parameter, OR all target field expressions
        var searchGroups = new LinkedHashMap<String, List<FilterSearchFieldModel>>();
        for (var sf : getSearchFields()) {
            searchGroups.computeIfAbsent(sf.getName(), k -> new ArrayList<>()).add(sf);
        }

        for (var entry : searchGroups.entrySet()) {
            var searchParamName = entry.getKey();
            var searchFieldList = entry.getValue();

            builder.beginControlFlow("if ($L != null && !$L.isBlank())", searchParamName, searchParamName);
            var searchSink = "__" + searchParamName + "Builder";
            builder.addStatement("var $L = new $T()", searchSink, BOOLEAN_BUILDER);
            for (int i = 0; i < searchFieldList.size(); i++) {
                var sf = searchFieldList.get(i);
                sf.addSearchPredicate(
                        builder, searchSink, searchParamName, i, getEntityPathType(), getJpaId().name());
            }
            builder.beginControlFlow("if ($L.hasValue())", searchSink);
            builder.addStatement("$L.and($L)", BUILDER_VAR_NAME, searchSink);
            builder.endControlFlow();
            builder.endControlFlow();
        }

        return builder.addStatement("return $L", BUILDER_VAR_NAME).build();
    }

    /**
     * Emits one filter's predicate into {@code sink}, combining it with {@code combinator}
     * ({@code and} for a plain filter, {@code or} for a member of a family).
     *
     * <p>When several mappings share the same exposed name, a String filter matches any of their targets;
     * a Boolean filter asks whether any of them is set; every other type falls back to the primary mapping.
     */
    private void addFieldFiltering(
            MethodSpec.Builder builder,
            FilterFieldModel field,
            LinkedHashMap<String, List<FilterFieldModel>> groups,
            String sink,
            String combinator
    ) {
        var group = groups.get(field.getName());
        if (group == null || group.size() <= 1) {
            // No duplicates — generate default filtering for the primary mapping
            field.addFiltering(builder, sink, combinator);
            return;
        }

        if (group.stream().allMatch(JpaEntityModel::isPlainBooleanMapping)) {
            addBooleanFieldFiltering(builder, field, group, sink, combinator);
            return;
        }

        // Duplicates present: for String-typed filters, OR all mapped targets using the primary's match mode.
        // Collection targets need an exists-subquery rather than a plain path, so they keep their own filtering.
        if (!field.getTypeName().equals(ClassName.get(String.class))
                || group.stream().anyMatch(f -> f.isScalarCollection() || f.isAllValues())) {
            // Non-string or unsupported types — fall back to primary mapping only
            field.addFiltering(builder, sink, combinator);
            return;
        }

        var primary = group.getFirst().getAnnotation();
        var mode = primary.stringMatchMode();
        var accentInsensitive = primary.accentInsensitive();

        // A *_ANY mode carries several values: each of them is matched against each target, all OR-ed
        if (field.isMultiString()) {
            addMultiStringFieldFiltering(builder, field, group, sink, combinator, mode, accentInsensitive);
            return;
        }

        var expr = "__" + field.getName() + "Expr";

        builder.beginControlFlow("if ($L != null && !$L.isBlank())", field.getName(), field.getName());
        // Initialize OR expression with the first mapping
        builder.addStatement(
                "var $L = $L",
                expr,
                FilterFieldModel.stringMatch(
                        "entity." + group.getFirst().getTargetFieldName(), mode, accentInsensitive, field.getName())
        );
        // Chain remaining mappings with .or(...)
        for (int i = 1; i < group.size(); i++) {
            builder.addStatement(
                    "$L = $L.or($L)",
                    expr,
                    expr,
                    FilterFieldModel.stringMatch(
                            "entity." + group.get(i).getTargetFieldName(), mode, accentInsensitive, field.getName())
            );
        }
        builder.addStatement("$L.$L($L)", sink, combinator, expr);
        builder.endControlFlow();
    }

    /** Whether a mapping compares a Boolean target with the parameter — not a presence check or a collection. */
    private static boolean isPlainBooleanMapping(FilterFieldModel field) {
        return BOOLEAN_TYPES.contains(field.getTypeName()) && !field.isPresent() && !field.isScalarCollection();
    }

    /**
     * Emits a Boolean filter whose exposed name maps to several targets, as the question "is any of them
     * set?": {@code true} matches rows with at least one target set, {@code false} those with none set, so
     * the two values always split the rows between them.
     */
    private void addBooleanFieldFiltering(
            MethodSpec.Builder builder,
            FilterFieldModel field,
            List<FilterFieldModel> group,
            String sink,
            String combinator
    ) {
        var param = field.getName();
        var expr = "__" + param + "Expr";

        builder.beginControlFlow("if ($L != null)", param);
        builder.addStatement("var $L = new $T()", expr, BOOLEAN_BUILDER);
        builder.beginControlFlow("if ($L)", param);
        for (var member : group) {
            builder.addStatement("$L.or(entity.$L.isTrue())", expr, member.getTargetFieldName());
        }
        builder.nextControlFlow("else");
        for (var member : group) {
            builder.addStatement("$L.and(entity.$L.isFalse())", expr, member.getTargetFieldName());
        }
        builder.endControlFlow();
        builder.addStatement("$L.$L($L)", sink, combinator, expr);
        builder.endControlFlow();
    }

    /**
     * Emits a multi-value string filter whose exposed name maps to several targets: every supplied value
     * is matched against every target and the results are OR-ed, so a row matches when any value matches
     * any of them.
     */
    private void addMultiStringFieldFiltering(
            MethodSpec.Builder builder,
            FilterFieldModel field,
            List<FilterFieldModel> group,
            String sink,
            String combinator,
            StringMatchMode mode,
            boolean accentInsensitive
    ) {
        var values = field.getName();
        var valueSink = field.multiValueSink();
        var value = field.multiValueVar();

        builder.beginControlFlow("if ($L != null && !$L.isEmpty())", values, values);
        builder.addStatement("var $L = new $T()", valueSink, BOOLEAN_BUILDER);
        builder.beginControlFlow("for (var $L : $L)", value, values);
        builder.beginControlFlow("if ($L == null || $L.isBlank())", value, value);
        builder.addStatement("continue");
        builder.endControlFlow();
        for (var member : group) {
            builder.addStatement("$L.or($L)", valueSink, FilterFieldModel.stringMatch(
                    "entity." + member.getTargetFieldName(), mode, accentInsensitive, value));
        }
        builder.endControlFlow();
        builder.beginControlFlow("if ($L.hasValue())", valueSink);
        builder.addStatement("$L.$L($L)", sink, combinator, valueSink);
        builder.endControlFlow();
        builder.endControlFlow();
    }

    /**
     * Requires at least one of an {@code EXISTS} family's targets to hold a value, whether or not any of
     * its parameters was sent. Members mapping to the same target contribute the check only once.
     */
    private void addFamilyPresence(MethodSpec.Builder builder, String sink, List<FilterFieldModel> members) {
        var checks = new LinkedHashSet<String>();
        for (var member : members) {
            checks.add(member.presenceExpression());
        }
        var iterator = checks.iterator();
        var expression = new StringBuilder(iterator.next());
        while (iterator.hasNext()) {
            expression.append(".or(").append(iterator.next()).append(")");
        }
        builder.addStatement("$L.and($L)", sink, expression.toString());
    }

    /**
     * How a family combines its members: {@code OR} unless a {@code @FilterFamily} on the entity — or on
     * one of its superclasses — declares otherwise.
     */
    private FamilyMatchMode familyMode(String family) {
        return getFilterFamilyModes().getOrDefault(family, FamilyMatchMode.OR);
    }

    /** The local {@code BooleanBuilder} a family's members are combined into. */
    private static String familyBuilderName(String family) {
        return "__family" + StringUtils.capitalize(family.replaceAll("[^A-Za-z0-9]", "_"));
    }

}
