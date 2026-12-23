package com.kivojenko.spring.forge.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Triggers the generation of a Spring REST controller and JPA repository for the annotated entity.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.CLASS)
public @interface WithRestController {
    /**
     * The base path for the generated controller.
     * If empty, a default path based on the entity name will be used.
     *
     * @return the base path
     */
    String path() default "";

    /**
     * The package name where the generated controller should be placed.
     * If empty, it will be placed in a default controller package.
     *
     * @return the package name
     */
    String packageName() default "";

    /**
     * Whether the generated controller should be abstract.
     * If true, the controller will be abstract, allowing for custom implementation later.
     *
     * @return true if the controller should be abstract, false otherwise
     */
    boolean makeAbstract() default false;

    /**
     * Whether the generated controller should expose only read endpoints.
     * If true, the controller extends {@code ForgeReadOnlyController} and only {@code GET /{path}},
     * {@code GET /{path}/{id}}, {@code HEAD /{path}/{id}}, {@code GET /{path}/count} and the read association
     * endpoints are generated; there is no create, update, patch, delete, get-or-create or write association
     * ({@code addNew}, {@code linkExisting}, {@code remove}) endpoint. The generated service is unchanged, so
     * hand-written code can still write.
     *
     * @return true if the controller should be read-only, false otherwise
     */
    boolean readOnly() default false;

    /**
     * Spring Security expression a caller must satisfy to use any endpoint of the generated controller,
     * e.g. {@code "hasRole('ADMIN')"}. It is generated as {@code @PreAuthorize} on every endpoint method,
     * so the application needs {@code spring-security} and {@code @EnableMethodSecurity}.
     * {@link #readAccess()} and {@link #writeAccess()} override it for read and write endpoints.
     * If empty (and no override is set), no access rule is generated.
     *
     * @return the access expression for all endpoints
     */
    String access() default "";

    /**
     * Spring Security expression for the read endpoints ({@code GET} and {@code HEAD}: list, count, by id,
     * existence and read association endpoints), e.g. {@code "permitAll()"}. Overrides {@link #access()}.
     *
     * @return the access expression for read endpoints
     */
    String readAccess() default "";

    /**
     * Spring Security expression for the write endpoints ({@code POST}, {@code PUT}, {@code PATCH},
     * {@code DELETE}: create, update, patch, delete, get-or-create and write association endpoints),
     * e.g. {@code "hasRole('ADMIN')"}. Overrides {@link #access()}.
     *
     * @return the access expression for write endpoints
     */
    String writeAccess() default "";

    /**
     * Whether default endpoints by id should allow slashes (e.g. {@code /{*id}}).
     * Applies to {@code String} ids only. An id that itself starts with a slash needs {@code //} in the URL,
     * which Spring Security refuses by default.
     *
     * @return true if default endpoints by id should allow slashes, false otherwise
     */
    boolean allowSlashes() default false;

    /**
     * The Jackson JSON view to apply to the generated REST controller as a default.
     * If {@link Void}, no default view is applied.
     *
     * @return the default JSON view class
     */
    Class<?> view() default Void.class;

    /**
     * The Jackson JSON view to apply to list endpoints (e.g. {@code /entities} / {@code findAll}).
     * If {@link Void}, falls back to {@link #view()}.
     *
     * @return the JSON view class for list endpoints
     */
    Class<?> listView() default Void.class;

    /**
     * The Jackson JSON view to apply to detail endpoints (e.g. {@code /entities/{id}} / {@code getById}).
     * If {@link Void}, falls back to {@link #view()}.
     *
     * @return the JSON view class for detail endpoints
     */
    Class<?> detailView() default Void.class;

    /**
     * The default sort properties to apply to list endpoints (e.g. {@code {"name"}}, {@code {"name,desc"}}).
     *
     * @return the default sort properties
     */
    String[] sort() default {};

    /**
     * The return type of the list endpoint (e.g. {@code /entities} / {@code findAll}):
     * a paged result or a plain list of all entities.
     *
     * @return the list return type
     */
    ListType listType() default ListType.PAGE;
}