package com.kivojenko.spring.forge.jpa.contract;

import java.lang.reflect.Type;
import java.util.List;
import org.springframework.beans.factory.BeanFactory;
import org.springframework.util.ClassUtils;

/**
 * What Forge's services ask of Jackson, in whichever version the application has: Jackson 2 when it is there, as
 * before, otherwise Jackson 3. The application's own mapper is used when it has exactly one.
 */
interface ForgeJson {

  /** {@code value} (a map, list or scalar from a request body) as {@code type}, generic types included. */
  Object convert(Object value, Type type);

  /** The properties a response shows: readable, not ignored, not the back side of a reference. */
  List<Property> written(Class<?> type);

  /** The properties a request body can set: with a setter or field, not ignored, not read-only. */
  List<Property> accepted(Class<?> type);

  /** A property's JSON name and the Java name it comes from. */
  record Property(String name, String internalName) {
  }

  static ForgeJson of(BeanFactory beans) {
    var loader = ForgeJson.class.getClassLoader();
    if (ClassUtils.isPresent("com.fasterxml.jackson.databind.ObjectMapper", loader)) {
      return Jackson2Json.of(beans);
    }
    if (ClassUtils.isPresent("tools.jackson.databind.ObjectMapper", loader)) {
      return Jackson3Json.of(beans);
    }
    throw new IllegalStateException("Spring Forge needs Jackson 2 (com.fasterxml.jackson.core:jackson-databind) or "
        + "Jackson 3 (tools.jackson.core:jackson-databind)");
  }
}
