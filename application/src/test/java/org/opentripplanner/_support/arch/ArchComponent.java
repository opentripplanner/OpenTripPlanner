package org.opentripplanner._support.arch;

import java.util.Collection;

public interface ArchComponent {
  String LOG_FRAMEWORK_NAME = "org.slf4j";

  /**
   * All Java packages in {@code java.*} and {@code javax.*}
   */
  Module JAVA_PACKAGES = Module.of(
    Package.of("java.."),
    Package.of("javax.(*).."),
    Package.of("jakarta.(*)..")
  );
  Module LOG_FRAMEWORK = Module.of(Package.of(LOG_FRAMEWORK_NAME));

  Collection<Package> packages();

  default Collection<String> packageIdentifiers() {
    return packages().stream().map(Package::packageIdentifier).toList();
  }
}
