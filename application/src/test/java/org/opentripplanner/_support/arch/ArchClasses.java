package org.opentripplanner._support.arch;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * Imports and caches the classes used by ArchUnit package rules. Importing all OTP classes takes
 * several seconds, so only the classes in the checked package are imported, once per JVM. This is
 * enough since the dependencies are read from the bytecode of the classes in that package.
 * <p>
 * ArchUnit also supports caching with the JUnit 5 {@code @ArchTest} annotation, but the tests
 * become slightly more complex by using it.
 */
public final class ArchClasses {

  private static final Map<String, JavaClasses> CLASSES_BY_PACKAGE = new ConcurrentHashMap<>();

  private ArchClasses() {}

  /**
   * Return the classes in the package given by an ArchUnit package identifier, like
   * {@code org.opentripplanner.apis.gtfs..}. Only the part before the first wildcard is used, so
   * the result may contain more classes than the identifier matches; filter them in the rule.
   */
  public static JavaClasses inPackage(String packageIdentifier) {
    return CLASSES_BY_PACKAGE.computeIfAbsent(importRoot(packageIdentifier), root ->
      new ClassFileImporter()
        .withImportOption(new ImportOption.DoNotIncludeTests())
        .importPackages(root)
    );
  }

  private static String importRoot(String packageIdentifier) {
    return Arrays.stream(packageIdentifier.split("\\.", -1))
      .takeWhile(segment -> !segment.isEmpty() && !segment.contains("*") && !segment.contains("("))
      .collect(Collectors.joining("."));
  }
}
