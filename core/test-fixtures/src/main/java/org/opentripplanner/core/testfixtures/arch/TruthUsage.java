package org.opentripplanner.core.testfixtures.arch;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.ArchConfiguration;
import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaMethodCall;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import java.net.URISyntaxException;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

/**
 * Google Truth is only allowed for assertions on collections, optionals, streams and arrays, and
 * for {@code contains}, {@code containsMatch} and {@code startsWith} checks on strings, where it
 * gives better readability and failure messages than JUnit. Everything else - equality, booleans,
 * null checks, numbers and exceptions - should use JUnit assertions.
 * <p>
 * ArchUnit only sees the test classes of the module running the check, so every module that uses
 * Truth must have a test calling {@link #verifyTestClasses(Class)}.
 */
public class TruthUsage {

  private static final String TRUTH_PACKAGE = "com.google.common.truth";

  private static final Set<String> SUBJECT_FACTORY_METHODS = Set.of("assertThat", "that");

  private static final Set<String> ALLOWED_SUBJECT_TYPES = Set.of(
    "java.lang.Iterable",
    "java.lang.String",
    "java.util.Map",
    "java.util.Optional",
    "java.util.OptionalDouble",
    "java.util.OptionalInt",
    "java.util.OptionalLong",
    "java.util.stream.IntStream",
    "java.util.stream.LongStream",
    "java.util.stream.Stream",
    "com.google.common.collect.Multimap",
    "com.google.common.collect.Multiset",
    "com.google.common.collect.Table"
  );

  private static final String STRING_SUBJECT = TRUTH_PACKAGE + ".StringSubject";

  private static final Set<String> ALLOWED_STRING_ASSERTIONS = Set.of(
    "contains",
    "containsMatch",
    "startsWith"
  );

  private static final DescribedPredicate<JavaMethodCall> A_TRUTH_ASSERTION_ON_A_DISALLOWED_TYPE =
    new DescribedPredicate<>(
      "Truth assertThat(...)/that(...) on a type other than a collection, optional, stream, " +
        "array or string, or a string assertion other than contains/containsMatch/startsWith"
    ) {
      @Override
      public boolean test(JavaMethodCall call) {
        var target = call.getTarget();
        // The compiler records inherited methods (e.g. isEqualTo) against the StringSubject type
        if (target.getOwner().getName().equals(STRING_SUBJECT)) {
          return !ALLOWED_STRING_ASSERTIONS.contains(target.getName());
        }
        if (
          !target.getOwner().getPackageName().equals(TRUTH_PACKAGE) ||
          !SUBJECT_FACTORY_METHODS.contains(target.getName())
        ) {
          return false;
        }
        List<JavaClass> params = target.getRawParameterTypes();
        return params.size() == 1 && !isAllowed(params.getFirst());
      }
    };

  /**
   * Check all test classes in the class path root (e.g. {@code target/test-classes}) containing
   * the given test class.
   */
  public static void verifyTestClasses(Class<?> anyTestClassInModule) {
    var config = ArchConfiguration.get();
    boolean resolveFromClassPath = config.resolveMissingDependenciesFromClassPath();
    // Only the names of the called methods and their parameter types are needed, so referenced
    // classes outside the module's test classes do not have to be resolved.
    config.setResolveMissingDependenciesFromClassPath(false);
    JavaClasses classes;
    try {
      classes = new ClassFileImporter().importPath(testClassesRoot(anyTestClassInModule));
    } finally {
      config.setResolveMissingDependenciesFromClassPath(resolveFromClassPath);
    }

    noClasses()
      .should()
      .callMethodWhere(A_TRUTH_ASSERTION_ON_A_DISALLOWED_TYPE)
      .because(
        "Truth should only be used for collections, optionals, streams, arrays and " +
          "string contains/containsMatch/startsWith. " +
          "Use JUnit assertions (assertEquals, assertTrue, assertNull, ...) for everything else."
      )
      .check(classes);
  }

  private static Path testClassesRoot(Class<?> type) {
    try {
      return Path.of(type.getProtectionDomain().getCodeSource().getLocation().toURI());
    } catch (URISyntaxException e) {
      throw new IllegalStateException(e);
    }
  }

  private static boolean isAllowed(JavaClass type) {
    return type.isArray() || ALLOWED_SUBJECT_TYPES.contains(type.getName());
  }
}
