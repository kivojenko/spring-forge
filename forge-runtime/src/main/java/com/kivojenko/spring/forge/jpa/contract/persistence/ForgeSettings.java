package com.kivojenko.spring.forge.jpa.contract.persistence;

import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.bind.PropertySourcesPlaceholdersResolver;
import org.springframework.boot.context.properties.source.ConfigurationPropertySources;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.Environment;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.UrlResource;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The settings of {@code springforge.yml} that apply while the application runs. A Spring property of the same name
 * prefixed with {@code springforge.} wins over the file.
 *
 * <p>Modules may each bring a {@code springforge.yml}: the first one on the classpath having a setting decides it.
 */
public final class ForgeSettings {
  private static final String FILE = "springforge.yml";

  private final Binder properties;
  private final Binder file;

  public ForgeSettings(Environment environment, ClassLoader classLoader) {
    properties = Binder.get(environment);
    file = new Binder(
        ConfigurationPropertySources.from(load(classLoader)),
        new PropertySourcesPlaceholdersResolver(environment)
    );
  }

  /** @param key in lower case with dashes, e.g. {@code counts.lock.at-most-for}, which also finds {@code atMostFor} */
  public <T> Optional<T> get(String key, Class<T> type) {
    var property = properties.bind("springforge." + key, type);
    return Optional.ofNullable(property.orElseGet(() -> file.bind(key, type).orElse(null)));
  }

  private static List<PropertySource<?>> load(ClassLoader classLoader) {
    try {
      var sources = new ArrayList<PropertySource<?>>();
      for (var urls = classLoader.getResources(FILE); urls.hasMoreElements(); ) {
        var url = urls.nextElement();
        sources.addAll(new YamlPropertySourceLoader().load(url.toString(), new UrlResource(url)));
      }
      return sources;
    } catch (IOException e) {
      throw new UncheckedIOException("Failed to read " + FILE, e);
    }
  }
}
