package com.kivojenko.spring.forge.job;

import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.env.Environment;
import org.springframework.boot.convert.DurationStyle;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.util.StringUtils;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Locale;
import java.util.stream.Collectors;

/**
 * A {@link ForgeJob} with its defaults and placeholders filled in.
 *
 * @param group the path of its {@link ForgeJobGroup}, or null
 * @param path  the path of its endpoint including the group's, or null for none
 */
record Job(
    Method method, String name, String cron, String group, String path, boolean background, String lockName,
    Duration lockAtMostFor
) {
  private static final String WORDS = "(?<=[a-z0-9])(?=[A-Z])|(?<=[A-Z])(?=[A-Z][a-z])";

  static Job of(Method method, Class<?> type, Environment environment, String lockPattern, Duration atMostFor) {
    var where = type.getName() + "." + method.getName();
    if (method.getParameterCount() > 0 || Modifier.isPrivate(method.getModifiers())) {
      throw new IllegalStateException("@ForgeJob on " + where + " needs a method that is not private and has no parameters");
    }
    var annotation = AnnotatedElementUtils.findMergedAnnotation(method, ForgeJob.class);
    var ofClass = AnnotatedElementUtils.findMergedAnnotation(type, ForgeJobGroup.class);
    var group = ofClass == null ? null : trim(ofClass.value());
    if (group != null && group.isEmpty()) {
      throw new IllegalStateException("@ForgeJobGroup on " + type.getName() + " needs a path");
    }
    var path = trim(annotation.path());
    if (group != null) {
      path = group + "/" + (path.isEmpty() ? method.getName() : path);
    }
    var lockName = annotation.lockName().isEmpty() ? lockPattern : annotation.lockName();
    var lockAtMostFor = environment.resolveRequiredPlaceholders(annotation.lockAtMostFor());
    try {
      return new Job(
          method,
          annotation.name().isEmpty() ? words(method.getName()) : annotation.name(),
          environment.resolveRequiredPlaceholders(annotation.cron()).strip(),
          group,
          path.isEmpty() ? null : path,
          annotation.background(),
          environment.resolveRequiredPlaceholders(lockName)
              .replace("{class}", type.getSimpleName()).replace("{method}", method.getName()),
          lockAtMostFor.isEmpty() ? atMostFor : DurationStyle.detectAndParse(lockAtMostFor)
      );
    } catch (IllegalArgumentException e) {
      throw new IllegalStateException("@ForgeJob on " + where + ": " + e.getMessage(), e);
    }
  }

  boolean isScheduled() {
    return !Scheduled.CRON_DISABLED.equals(cron);
  }

  /** When it first runs from the start of today on, for the order within a group. */
  LocalDateTime firstRun() {
    var next = isScheduled()
        ? CronExpression.parse(cron).next(LocalDate.now().atStartOfDay().minusSeconds(1))
        : null;
    return next == null ? LocalDateTime.MAX : next;
  }

  /** {@code addContainsSLE} becomes {@code Add contains SLE}. */
  static String words(String method) {
    return StringUtils.capitalize(Arrays.stream(method.split(WORDS))
        .map(word -> word.length() > 1 && word.equals(word.toUpperCase(Locale.ROOT)) ? word : word.toLowerCase(Locale.ROOT))
        .collect(Collectors.joining(" ")));
  }

  static String trim(String path) {
    return StringUtils.trimTrailingCharacter(StringUtils.trimLeadingCharacter(path.strip(), '/'), '/');
  }
}
