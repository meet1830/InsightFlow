package com.meetmehta.insightflow;

import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;
import static org.assertj.core.api.Assertions.assertThat;

import com.tngtech.archunit.core.domain.*;
import com.tngtech.archunit.core.importer.*;
import java.util.List;
import org.junit.jupiter.api.Test;

class ArchitectureTest {
  private static final String ROOT = "com.meetmehta.insightflow";

  @Test
  void modulesUsePublicContractsWithoutCycles() {
    var classes =
        new ClassFileImporter()
            .withImportOption(new ImportOption.DoNotIncludeTests())
            .importPackages(ROOT);
    slices().matching(ROOT + ".(*)..").should().beFreeOfCycles().check(classes);
    assertThat(violations(classes, ROOT)).isEmpty();
  }

  @Test
  void detectsCrossModuleAccess() {
    assertThat(violations(new ClassFileImporter().importPackages("fixture"), "fixture"))
        .anyMatch(message -> message.contains("Hidden"));
  }

  private List<String> violations(JavaClasses classes, String root) {
    return classes.stream()
        .flatMap(c -> c.getDirectDependenciesFromSelf().stream())
        .filter(
            dep -> {
              String source = dep.getOriginClass().getPackageName();
              String target = dep.getTargetClass().getPackageName();
              return belongsToApplication(source, root)
                  && belongsToApplication(target, root)
                  && !feature(source, root).equals(feature(target, root))
                  && !isPublicApi(target, root);
            })
        .map(Dependency::getDescription)
        .toList();
  }

  private boolean belongsToApplication(String name, String root) {
    return name.startsWith(root + ".");
  }

  private String feature(String name, String root) {
    return name.substring(root.length() + 1).split("\\.")[0];
  }

  private boolean isPublicApi(String name, String root) {
    String api = root + "." + feature(name, root) + ".api";
    return name.equals(api) || name.startsWith(api + ".");
  }
}
