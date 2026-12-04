package com.kivojenko.spring.forge.jpa.model.relation.toCollection.oneToMany;

import com.kivojenko.spring.forge.jpa.model.relation.EndpointRelation;
import com.squareup.javapoet.MethodSpec;
import com.squareup.javapoet.ParameterizedTypeName;
import lombok.experimental.SuperBuilder;

import javax.lang.model.element.Modifier;

import static com.kivojenko.spring.forge.jpa.utils.ClassNameUtils.GET_MAPPING;
import static com.kivojenko.spring.forge.jpa.utils.ClassNameUtils.ITERABLE;
import static com.kivojenko.spring.forge.jpa.utils.StringUtils.capitalize;

@SuperBuilder
public class ReadOneToManyEndpointRelation extends EndpointRelation {

  @Override
  public boolean isReadEndpoint() {
    return true;
  }
  private final String methodName;

  protected String generatedMethodName() {
    return methodName != null ? methodName : "get" + capitalize(getFieldName());
  }

  @Override
  public MethodSpec getControllerMethod() {
    return MethodSpec
        .methodBuilder(generatedMethodName())
        .addJavadoc("Retrieves the {@link $T} entities associated with the {@link $T} by its ID.\n", targetEntityModel.getEntityType(), entityModel.getEntityType())
        .addJavadoc("@param $L the ID of the {@link $T} entity\n", baseIdParamName(), entityModel.getEntityType())
        .addJavadoc("@param sort the sorting parameters\n")
        .addJavadoc("@return an iterable of associated {@link $T} entities\n", targetEntityModel.getEntityType())
        .addModifiers(Modifier.PUBLIC)
        .addAnnotation(annotation(GET_MAPPING))
        .returns(ParameterizedTypeName.get(ITERABLE, targetEntityModel.getEntityType()))
        .addParameter(baseParamSpec(true))
        .addParameter(sortParamSpec())
        .addStatement(readStatement(generatedMethodName(), methodName == null))
        .build();
  }

}

