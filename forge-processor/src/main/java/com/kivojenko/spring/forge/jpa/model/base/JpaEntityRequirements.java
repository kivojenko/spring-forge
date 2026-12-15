package com.kivojenko.spring.forge.jpa.model.base;

import com.kivojenko.spring.forge.annotation.GetOrCreate;
import com.kivojenko.spring.forge.annotation.ListType;
import com.kivojenko.spring.forge.annotation.WithJpaRepository;
import com.kivojenko.spring.forge.annotation.WithRestController;
import com.kivojenko.spring.forge.annotation.WithService;
import com.kivojenko.spring.forge.config.SpringForgeConfig;
import com.kivojenko.spring.forge.jpa.factory.EndpointRelationResolver;
import com.squareup.javapoet.ClassName;
import com.squareup.javapoet.ParameterizedTypeName;
import com.squareup.javapoet.TypeName;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import javax.annotation.processing.ProcessingEnvironment;
import javax.lang.model.element.TypeElement;
import javax.lang.model.type.DeclaredType;
import javax.lang.model.type.MirroredTypesException;
import javax.lang.model.type.TypeMirror;

/**
 * Requirements and configuration flags for a JPA entity model.
 *
 * @param hasName               whether the entity has name property
 * @param repositoryAnnotation  annotation for repository configuration
 * @param repositoryInterfaces  additional interfaces for the repository
 * @param serviceAnnotation     annotation for service configuration
 * @param controllerAnnotation  annotation for controller configuration
 * @param getOrCreateAnnotations "get or create" operation configurations, one per declared annotation
 * @param controllerView        Jackson JSON view for controller serialization
 * @param controllerListView    Jackson JSON view for list endpoints
 * @param controllerDetailView  Jackson JSON view for detail endpoints
 */
public record JpaEntityRequirements(
        boolean hasName,
        WithJpaRepository repositoryAnnotation,
        List<TypeName> repositoryInterfaces,
        WithService serviceAnnotation,
        WithRestController controllerAnnotation,
        List<GetOrCreate> getOrCreateAnnotations,
        Boolean explicitAllowSlashes,
        TypeName controllerView,
        TypeName controllerListView,
        TypeName controllerDetailView
)
{
    public JpaEntityRequirements(
            boolean hasName,
            WithJpaRepository repositoryAnnotation,
            List<TypeName> repositoryInterfaces,
            WithService serviceAnnotation,
            WithRestController controllerAnnotation,
            List<GetOrCreate> getOrCreateAnnotations
    ) {
        this(hasName, repositoryAnnotation, repositoryInterfaces, serviceAnnotation, controllerAnnotation, getOrCreateAnnotations, null, null, null, null);
    }

    public JpaEntityRequirements(
            boolean hasName,
            WithJpaRepository repositoryAnnotation,
            List<TypeName> repositoryInterfaces,
            WithService serviceAnnotation,
            WithRestController controllerAnnotation,
            List<GetOrCreate> getOrCreateAnnotations,
            Boolean explicitAllowSlashes
    ) {
        this(hasName, repositoryAnnotation, repositoryInterfaces, serviceAnnotation, controllerAnnotation, getOrCreateAnnotations, explicitAllowSlashes, null, null, null);
    }

    public JpaEntityRequirements(
            boolean hasName,
            WithJpaRepository repositoryAnnotation,
            List<TypeName> repositoryInterfaces,
            WithService serviceAnnotation,
            WithRestController controllerAnnotation,
            List<GetOrCreate> getOrCreateAnnotations,
            Boolean explicitAllowSlashes,
            TypeName controllerView
    ) {
        this(hasName, repositoryAnnotation, repositoryInterfaces, serviceAnnotation, controllerAnnotation, getOrCreateAnnotations, explicitAllowSlashes, controllerView, null, null);
    }

    /**
     * Resolves requirements for the given entity by checking its annotations and implemented interfaces.
     *
     * @param entity the entity type element
     * @param env    the processing environment
     * @return the resolved requirements
     */
    public static JpaEntityRequirements resolveRequirements(TypeElement entity, ProcessingEnvironment env) {
        var elements = env.getElementUtils();
        var types = env.getTypeUtils();

        var hasNameType = elements.getTypeElement("com.kivojenko.spring.forge.jpa.contract.HasName");
        var hasName = hasNameType != null && types.isAssignable(entity.asType(), hasNameType.asType());

        var controllerAnnotation = entity.getAnnotation(WithRestController.class);
        var serviceAnnotation = entity.getAnnotation(WithService.class);
        var repositoryAnnotation = entity.getAnnotation(WithJpaRepository.class);
        var repositoryInterfaces = resolveRepositoryInterfaces(entity, repositoryAnnotation, env);

        var getOrCreateAnnotations = List.of(entity.getAnnotationsByType(GetOrCreate.class));

        Boolean explicitAllowSlashes = null;
        var withRestControllerType = elements.getTypeElement(WithRestController.class.getCanonicalName());
        if (withRestControllerType != null) {
            for (var mirror : entity.getAnnotationMirrors()) {
                if (types.isSameType(mirror.getAnnotationType(), withRestControllerType.asType())) {
                    for (var entry : mirror.getElementValues().entrySet()) {
                        if (entry.getKey().getSimpleName().contentEquals("allowSlashes")) {
                            explicitAllowSlashes = (Boolean) entry.getValue().getValue();
                            break;
                        }
                    }
                    break;
                }
            }
        }

        var controllerView = controllerAnnotation != null ? EndpointRelationResolver.resolveView(controllerAnnotation::view) : null;
        var controllerListView = controllerAnnotation != null ? EndpointRelationResolver.resolveView(controllerAnnotation::listView) : null;
        var controllerDetailView = controllerAnnotation != null ? EndpointRelationResolver.resolveView(controllerAnnotation::detailView) : null;

        return new JpaEntityRequirements(
                hasName,
                repositoryAnnotation,
                repositoryInterfaces,
                serviceAnnotation,
                controllerAnnotation,
                getOrCreateAnnotations,
                explicitAllowSlashes,
                controllerView,
                controllerListView,
                controllerDetailView
        );
    }

    private static List<TypeName> resolveRepositoryInterfaces(TypeElement entity, WithJpaRepository repositoryAnnotation, ProcessingEnvironment env) {
        var entityTypeName = TypeName.get(entity.asType());
        var result = new LinkedHashSet<TypeName>();
        if (repositoryAnnotation != null) {
            result.addAll(annotatedRepositoryInterfaces(repositoryAnnotation, entityTypeName, env));
        }
        result.addAll(configuredRepositoryInterfaces(entity, entityTypeName, env));
        return List.copyOf(result);
    }

    /** The interfaces {@code repository.interfaces} in {@code springforge.yml} gives to entities of this type. */
    private static List<TypeName> configuredRepositoryInterfaces(TypeElement entity, TypeName entityTypeName, ProcessingEnvironment env) {
        var elements = env.getElementUtils();
        var types = env.getTypeUtils();
        var result = new ArrayList<TypeName>();
        SpringForgeConfig.repositoryInterfaces.forEach((typeName, interfaceNames) -> {
            var type = elements.getTypeElement(typeName);
            if (type == null || !types.isAssignable(types.erasure(entity.asType()), types.erasure(type.asType()))) return;
            interfaceNames
                    .stream()
                    .map(elements::getTypeElement)
                    .filter(Objects::nonNull) // reported by the processor
                    .forEach(repositoryInterface -> result.add(parameterizeIfGeneric(types.erasure(repositoryInterface.asType()), entityTypeName)));
        });
        return result;
    }

    private static List<TypeName> annotatedRepositoryInterfaces(WithJpaRepository repositoryAnnotation, TypeName entityTypeName, ProcessingEnvironment env) {
        List<TypeName> result = new ArrayList<>();
        try {
            for (Class<?> clazz : repositoryAnnotation.interfaces()) {
                var typeElement = env.getElementUtils().getTypeElement(clazz.getCanonicalName());
                result.add(parameterizeIfGeneric(typeElement.asType(), entityTypeName));
            }
        } catch (MirroredTypesException mte) {
            for (TypeMirror mirror : mte.getTypeMirrors()) {
                result.add(parameterizeIfGeneric(mirror, entityTypeName));
            }
        }
        return result;
    }

    private static TypeName parameterizeIfGeneric(TypeMirror mirror, TypeName entityTypeName) {
        var typeName = TypeName.get(mirror);
        if (mirror instanceof DeclaredType declaredType) {
            var element = declaredType.asElement();
            if (element instanceof TypeElement typeElement && !typeElement.getTypeParameters().isEmpty()) {
                if (typeElement.getTypeParameters().size() == 1 && typeName instanceof ClassName className) {
                    return ParameterizedTypeName.get(className, entityTypeName);
                }
            }
        }
        return typeName;
    }

    public boolean wantsRepository() {
        return repositoryAnnotation != null || wantsService() || wantsController();
    }

    public boolean wantsAbstractRepository() {
        return repositoryAnnotation != null && repositoryAnnotation.makeAbstract();
    }

    public boolean wantsService() {
        return serviceAnnotation != null || wantsGetOrCreate() || wantsController();
    }

    public boolean wantsGetOrCreate() {
        return getOrCreateAnnotations != null && !getOrCreateAnnotations.isEmpty();
    }

    public boolean wantsAbstractService() {
        return serviceAnnotation != null && serviceAnnotation.makeAbstract();
    }

    public boolean wantsController() {
        return controllerAnnotation != null;
    }

    public boolean wantsAbstractController() {
        return controllerAnnotation != null && controllerAnnotation.makeAbstract();
    }

    public boolean wantsReadOnlyController() {
        return controllerAnnotation != null && controllerAnnotation.readOnly();
    }

    /** The {@code @PreAuthorize} expression for read endpoints, or {@code null} if none. */
    public String readAccess() {
        return effectiveAccess(controllerAnnotation == null ? "" : controllerAnnotation.readAccess());
    }

    /** The {@code @PreAuthorize} expression for write endpoints, or {@code null} if none. */
    public String writeAccess() {
        return effectiveAccess(controllerAnnotation == null ? "" : controllerAnnotation.writeAccess());
    }

    private String effectiveAccess(String specific) {
        if (specific != null && !specific.isBlank()) return specific;
        var shared = controllerAnnotation == null ? "" : controllerAnnotation.access();
        return shared == null || shared.isBlank() ? null : shared;
    }

    public boolean wantsAllowSlashes() {
        if (explicitAllowSlashes != null) {
            return explicitAllowSlashes;
        }
        return SpringForgeConfig.allowSlashes;
    }

    public TypeName effectiveListView() {
        return controllerListView != null ? controllerListView : controllerView;
    }

    public TypeName effectiveDetailView() {
        return controllerDetailView != null ? controllerDetailView : controllerView;
    }

    public String[] sort() {
        return controllerAnnotation != null ? controllerAnnotation.sort() : new String[0];
    }

    public ListType listType() {
        return controllerAnnotation != null ? controllerAnnotation.listType() : ListType.PAGE;
    }

}
