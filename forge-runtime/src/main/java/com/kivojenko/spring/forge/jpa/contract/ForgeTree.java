package com.kivojenko.spring.forge.jpa.contract;

import com.fasterxml.jackson.annotation.JacksonAnnotationsInside;
import com.kivojenko.spring.forge.jpa.contract.json.Jackson2ReferenceSerializer;
import com.kivojenko.spring.forge.jpa.contract.json.ReferenceSerializer;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks the associations that make an entity a tree: the {@code @ManyToOne} to its parent and, optionally, the
 * {@code @OneToMany(mappedBy)} to its children, both of the entity's own type.
 *
 * <p>In JSON both are references, read and written as {@code {"parent": {"id": 1}, "children": [{"id": 2}]}}.
 * {@link ForgeService} replaces them with the stored rows on create, {@code PUT} and {@code PATCH}, moves the children,
 * and answers an unknown id or a loop with {@code 400 Bad Request}.
 *
 * <p>An id called something else keeps its name: {@code {"parent": {"code": "A"}}}.
 */
@Target(ElementType.FIELD)
@Retention(RetentionPolicy.RUNTIME)
@JacksonAnnotationsInside
@tools.jackson.databind.annotation.JsonSerialize(using = ReferenceSerializer.class)
@com.fasterxml.jackson.databind.annotation.JsonSerialize(using = Jackson2ReferenceSerializer.class)
public @interface ForgeTree {}
