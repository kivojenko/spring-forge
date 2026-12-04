package com.kivojenko.spring.forge.annotation.filter;

import java.lang.annotation.ElementType;
import java.lang.annotation.Repeatable;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Indicates that the annotated field should be used as a filter field.
 */
@Target(ElementType.FIELD)
@Retention(RetentionPolicy.SOURCE)
@Repeatable(FilterFields.class)
public @interface FilterField {
  /**
   * Defines how string values are matched when filtering (e.g., contains, starts with).
   *
   * <p>A {@code *_ANY} mode matches several values instead of one: the filter parameter becomes a
   * {@code Set<String>} bound from a repeated query parameter ({@code ?name=alfa&name=beta}) and a row
   * matches when any of the values does, using the match of the corresponding single-value mode.
   *
   * @return the string match mode to apply
   */
  StringMatchMode stringMatchMode() default StringMatchMode.CONTAINS;

  /**
   * Makes the string match accent-insensitive: both the target and the supplied value are passed through
   * PostgreSQL's {@code unaccent()} before the {@link #stringMatchMode()} comparison, so {@code madara}
   * matches {@code MÁDARA} (with an {@code *_IGNORE_CASE} mode) and {@code mádara} matches {@code madara}.
   * Combine it with an {@code *_IGNORE_CASE} mode to ignore case as well.
   *
   * <p>Requires the {@code unaccent} extension in the database ({@code CREATE EXTENSION IF NOT EXISTS
   * unaccent}). Ignored for targets that are not strings.
   *
   * @return {@code true} to ignore accents and other diacritics when matching
   */
  boolean accentInsensitive() default false;

  /**
   * Defines how elements of a collection field must match the provided filter values.
   *
   * @return the iterable match mode (e.g., ANY or ALL)
   */
  IterableMatchMode iterableMatchMode() default IterableMatchMode.ANY;

  /**
   * The mode used by an {@link IterableMatchMode#CHOOSE} filter when the request does not send a
   * {@code <name>MatchMode} parameter (or sends an unrecognised one). Must be {@link IterableMatchMode#ANY}
   * or {@link IterableMatchMode#ALL}; ignored by every other iterable match mode.
   *
   * @return the iterable match mode applied when the request does not choose one
   */
  IterableMatchMode defaultIterableMatchMode() default IterableMatchMode.ANY;

  /**
   * Defines how comparable values (numbers, dates) are matched: exact value, range, or either.
   *
   * @return the comparison match mode
   */
  ComparisonMatchMode comparisonMatchMode() default ComparisonMatchMode.EXACT_OR_RANGE;

  /**
   * Defines whether the lower bound of a range is inclusive or exclusive when range filtering is used.
   *
   * @return the minimum bound mode
   */
  RangeBoundMode minBoundMode() default RangeBoundMode.INCLUDES;

  /**
   * Defines whether the upper bound of a range is inclusive or exclusive when range filtering is used.
   *
   * @return the maximum bound mode
   */
  RangeBoundMode maxBoundMode() default RangeBoundMode.INCLUDES;

  /**
   * The name of the parameter in the filter DTO.
   * If empty, the name of the annotated field is used ({@code has<Field>} when {@link #isPresent()} is set).
   *
   * <p>Several mappings may share a name. A {@code String} parameter then matches any of their targets, and a
   * {@code Boolean} one asks whether any of them is set: {@code true} matches rows with at least one target set,
   * {@code false} rows with none set. Any other type reads only the first mapping.
   *
   * @return the filter parameter name
   */
  String name() default "";

  /**
   * The name of the field in the entity that this filter field targets.
   * If empty, the name of the annotated field is used.
   *
   * <p>If the annotated field is an association, the target field is resolved relative to that association
   * (e.g., {@code @FilterField(targetField = "name")} on a {@code Category} field targets {@code category.name}).
   *
   * <p>If the annotated field is not an association, the target field is treated as an absolute path from the root entity
   * (e.g., {@code @FilterField(targetField = "category.name")} on a transient {@code String} field).
   *
   * <p>Collections along the path are traversed element-wise: an intermediate one with QueryDSL's {@code any()},
   * and a collection at the end of the path with an {@code exists} subquery, so the filter takes a single value of
   * the element type (e.g., {@code @FilterField(targetField = "hexColors")} on an embedded {@code dye} field whose
   * {@code hexColors} is an {@code @ElementCollection List<String>} exposes a {@code String dye} parameter).
   *
   * @return the target field name
   */
  String targetField() default "";

  /**
   * Groups this filter with every other filter that declares the same family.
   * Filters inside one family are combined with {@code OR} instead of {@code AND}, and the family as a
   * whole is {@code AND}-ed with the remaining filters.
   *
   * <p>Each member keeps its own parameter, type and match modes — only the way their predicates are
   * combined changes. Parameters that are not sent contribute nothing to the family, and a family with a
   * single member behaves exactly like an ungrouped filter. A member's min and max form one range: they are
   * {@code AND}-ed with each other before the range joins the family.
   *
   * <p>For example, {@code family = "search"} on both a {@code title} and a {@code summary} field makes
   * {@code ?title=phone&summary=phone} match rows whose title <em>or</em> summary matches — while a filter
   * outside the family still narrows the result.
   *
   * @return the family this filter belongs to, or an empty string when it is not grouped
   */
  String family() default "";

  /**
   * Indicates whether this filter field is required.
   * If {@code true}, the generated filter DTO will include validation annotations
   * (like {@code @NotNull}), and the controller will enforce its presence.
   *
   * @return {@code true} if the field is required, {@code false} otherwise
   */
  boolean required() default false;
  /**
   * Indicates whether this filter field should also match null values in the database.
   * If {@code true}, the generated filtering logic will include an OR condition for the field being null.
   *
   * @return {@code true} if null values should be included, {@code false} otherwise
   */
  boolean orNull() default false;

  /**
   * Turns this filter into a presence check. The generated filter DTO gets a {@code Boolean} field:
   * {@code true} matches rows where the target is not null (or, for collections, not empty),
   * {@code false} matches rows where it is null (or empty). All match modes are ignored.
   *
   * <p>When {@link #name()} is empty the parameter is named {@code has<Field>} (e.g., {@code hasDescription}),
   * so a presence filter can sit next to a regular one on the same field. Combined with {@link #targetField()},
   * the check applies to that target (e.g., {@code @FilterField(targetField = "colorIndex", isPresent = true)}
   * on an embedded {@code dye} field exposes {@code hasDye} checking {@code dye.colorIndex}).
   *
   * @return {@code true} if this filter checks for presence of a value
   */
  boolean isPresent() default false;

}