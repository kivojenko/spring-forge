package com.kivojenko.spring.forge.config;

import lombok.Data;
import lombok.SneakyThrows;
import org.yaml.snakeyaml.Yaml;

import javax.annotation.processing.ProcessingEnvironment;
import javax.tools.Diagnostic;
import javax.tools.StandardLocation;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Configuration for Spring Forge, loaded from {@code springforge.yml} or processing options.
 */
@Data
public final class SpringForgeConfig {

  /**
   * The base package for generated repositories.
   */
  public static String repositoryPackage;

  /**
   * The base package for generated services.
   */
  public static String servicePackage;

  /**
   * The base package for generated controllers.
   */
  public static String controllerPackage;

  /**
   * The base package for generated filters.
   */
  public static String filterPackage;

  public static int pageSize = 20;

  public static int getAllPageSize = Integer.MAX_VALUE;

  public static boolean allowSlashes = false;

  /**
   * Whether controllers are generated in the module of their entities. If {@code false}, the module only records which
   * controllers it left out.
   */
  public static boolean generateControllers = true;

  /**
   * Whether to generate the controllers left out of the modules on the classpath.
   */
  public static boolean controllersFromDependencies = false;

  /**
   * The package whose sub-packages the generated classes follow, or {@code null} if they do not.
   */
  public static String packagesFrom;

  /**
   * Sub-packages of {@link #packagesFrom} mapped to the sub-package their generated classes go to.
   */
  public static Map<String, String> packageMappings = Map.of();

  /**
   * Interfaces added to the repositories of all entities of a type: the type's name to the interfaces' names.
   */
  public static Map<String, List<String>> repositoryInterfaces = Map.of();

  private static final String OPTION_PREFIX = "springforge.";

  private static final String CONFIG_FILE_OPTION = OPTION_PREFIX + "config";

  private static final List<String> OPTION_KEYS = List.of(
      "repository.package",
      "service.package",
      "controller.package",
      "filter.package",
      "page.size",
      "getAll.page.size",
      "controller.allowSlashes",
      "allowSlashes",
      "controller.generate",
      "controller.fromDependencies",
      "packages.from"
  );

  private static Map<String, Object> yaml = null;
  private static Map<String, String> options = Map.of();

  /**
   * The compiler options ({@code -Aspringforge.<key>=<value>}) that can set or override a configuration key.
   *
   * @return the names of the supported options
   */
  public static Set<String> supportedOptions() {
    return Stream
        .concat(Stream.of(CONFIG_FILE_OPTION), OPTION_KEYS.stream().map(OPTION_PREFIX::concat))
        .collect(Collectors.toUnmodifiableSet());
  }

  /**
   * Indicates whether the configuration has been loaded.
   */
  public static boolean isLoaded() {
    return yaml != null && !yaml.isEmpty();
  }

  /**
   * Loads the configuration using the provided processing environment.
   * Configuration is first attempted to be loaded from {@code src/main/resources/springforge.yml},
   * and then merged with or overridden by compiler options prefixed with {@code springforge.}.
   *
   * @param env the processing environment
   */
  public static void load(ProcessingEnvironment env) {
    options = env.getOptions();
    yaml = loadYaml(env);

    repositoryPackage = stringFromConfig("repository.package");
    servicePackage = stringFromConfig("service.package");
    controllerPackage = stringFromConfig("controller.package");
    filterPackage = stringFromConfig("filter.package");

    // Every setting is assigned, so that none is left over from a previous compilation in the same JVM
    pageSize = intFromConfig("page.size", 20);
    getAllPageSize = intFromConfig("getAll.page.size", Integer.MAX_VALUE);
    generateControllers = booleanFromConfig("controller.generate", true);
    controllersFromDependencies = booleanFromConfig("controller.fromDependencies", false);

    packagesFrom = stringFromConfig("packages.from");
    packageMappings = new LinkedHashMap<>();
    listsFromYaml("packages.map").forEach((from, to) -> packageMappings.put(from, to.getFirst()));
    repositoryInterfaces = listsFromYaml("repository.interfaces");

    var newAllowSlashes = stringFromConfig("controller.allowSlashes");
    if (newAllowSlashes == null) {
      newAllowSlashes = stringFromConfig("controller.allow-slashes");
    }
    if (newAllowSlashes == null) {
      newAllowSlashes = stringFromConfig("allowSlashes");
    }
    allowSlashes = Boolean.parseBoolean(newAllowSlashes);
  }

  /**
   * Loads the YAML configuration from the file named by {@code -Aspringforge.config}, else from the project resources.
   *
   * @param env the processing environment
   * @return a map representing the YAML content, or an empty map if not found
   */
  @SneakyThrows
  private static Map<String, Object> loadYaml(ProcessingEnvironment env) {
    var configFile = env.getOptions().get(CONFIG_FILE_OPTION);
    if (configFile != null) {
      try (var content = new FileInputStream(configFile)) {
        return new Yaml().load(content);
      } catch (IOException e) {
        env.getMessager().printMessage(Diagnostic.Kind.ERROR, "Failed to read " + configFile + ": " + e.getMessage());
        return Map.of();
      }
    }
    try {
      var r = env.getFiler().getResource(StandardLocation.CLASS_OUTPUT, "", "doesntmatter").toUri();
      var projectRoot = Path.of(r).getParent().getParent().getParent().getParent().getParent();

      var properties = Path.of(projectRoot.toString(), "src", "main", "resources", "springforge.yml");
      return new Yaml().load(new FileInputStream(properties.toFile()));

    } catch (Exception e) {
      env.getMessager()
          .printMessage(Diagnostic.Kind.WARNING,
                        "Failed to read springforge.yml: " + e.getClass().getName() + ": " + e.getMessage());

      return Map.of();
    }
  }

  /** A map whose values are either one string or a list of them; its keys may contain dots. */
  private static Map<String, List<String>> listsFromYaml(String path) {
    var result = new LinkedHashMap<String, List<String>>();
    if (fromYaml(path) instanceof Map<?, ?> map) {
      map.forEach((key, value) -> {
        var values = value instanceof List<?> list ? list : value == null ? List.of() : List.of(value);
        if (!values.isEmpty()) result.put(key.toString(), values.stream().map(Object::toString).toList());
      });
    }
    return result;
  }

  private static int intFromConfig(String path, int defaultValue) {
    var value = stringFromConfig(path);
    return value == null ? defaultValue : Integer.parseInt(value);
  }

  private static boolean booleanFromConfig(String path, boolean defaultValue) {
    var value = stringFromConfig(path);
    return value == null ? defaultValue : Boolean.parseBoolean(value);
  }

  private static String stringFromConfig(String path) {
    var option = options.get(OPTION_PREFIX + path);
    if (option != null) {
      return option;
    }
    Object value = fromYaml(path);
    if (value == null) {
      return null;
    }
    return value.toString();
  }

  /**
   * Retrieves a string value from a nested map based on a dot-separated path.
   *
   * @param path the dot-separated path (e.g., "service.package")
   * @return the string value if found and is a string, {@code null} otherwise
   */
  private static Object fromYaml(String path) {
      if (yaml == null || yaml.isEmpty()) {
          return null;
      }

    Object current = yaml;
    for (var key : path.split("\\.")) {
        if (!(current instanceof Map<?, ?> map)) {
            return null;
        }
      current = map.get(key);
    }
    return current;
  }
}
