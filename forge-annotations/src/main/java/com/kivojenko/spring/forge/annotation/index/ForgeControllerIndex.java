package com.kivojenko.spring.forge.annotation.index;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Lists the entities whose controllers were left out of a module compiled with {@code controller.generate: false},
 * for the module that generates them with {@code controller.fromDependencies: true}.
 * Written by the processor; not meant to be used by hand.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.CLASS)
public @interface ForgeControllerIndex {
    /**
     * @return the fully qualified names of the entities
     */
    String[] value();
}
