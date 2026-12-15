package com.kivojenko.spring.forge.jpa.factory;

import com.kivojenko.spring.forge.jpa.model.base.JpaEntityModel;
import lombok.Setter;

import javax.annotation.processing.ProcessingEnvironment;
import javax.annotation.processing.RoundEnvironment;
import javax.lang.model.element.TypeElement;
import java.util.HashMap;
import java.util.List;
import java.util.Map;


/**
 * Factory for creating and caching {@link JpaEntityModel} instances.
 */
public final class JpaEntityModelFactory {

    private static final Map<TypeElement, JpaEntityModel> CACHE = new HashMap<>();
    @Setter
    private static ProcessingEnvironment env;
    @Setter
    private static RoundEnvironment roundEnv;

    public static RoundEnvironment getRoundEnv() {
        return roundEnv;
    }

    /**
     * Returns all cached entity models.
     *
     * @return a list of all entity models
     */
    public static List<JpaEntityModel> getAll() {
        return CACHE.values().stream().toList();
    }

    /**
     * Gets or creates the entity model for the given type element.
     *
     * @param entity the entity type element
     * @return the entity model
     */
    public static JpaEntityModel get(TypeElement entity) {
        if (entity == null) {
            return null;
        }
        return CACHE.computeIfAbsent(entity, e -> new JpaEntityModel(env, e));
    }

    /** Drops everything kept from the current compilation: models and both environments. */
    public static void clear() {
        CACHE.clear();
        env = null;
        roundEnv = null;
    }
}
