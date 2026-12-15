package com.kivojenko.spring.forge.jpa.contract.persistence;

import com.kivojenko.spring.forge.jpa.contract.SharedValueResolver;
import jakarta.persistence.EntityManagerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.context.annotation.Bean;

/** Connects the {@link SharedValueResolver} beans of the application to Hibernate. */
@AutoConfiguration
@ConditionalOnClass(name = {"org.hibernate.SessionFactory", "jakarta.persistence.EntityManagerFactory"})
public class SharedValuesAutoConfiguration {

  @Bean
  SharedValues forgeSharedValues(
      ObjectProvider<SharedValueResolver<?>> resolvers, ObjectProvider<EntityManagerFactory> factories
  ) {
    return new SharedValues(resolvers, factories);
  }
}
