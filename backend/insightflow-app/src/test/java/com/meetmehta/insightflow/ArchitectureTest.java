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
              if (!source.startsWith(root + ".") || !target.startsWith(root + ".")) return false;
              String origin = source.substring(root.length() + 1).split("\\.")[0];
              String[] path = target.substring(root.length() + 1).split("\\.");
              return !origin.equals(path[0]) && (path.length < 2 || !path[1].equals("api"));
            })
        .map(Dependency::getDescription)
        .toList();
  }
}
