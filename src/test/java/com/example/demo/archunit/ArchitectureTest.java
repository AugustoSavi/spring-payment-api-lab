package com.example.demo.archunit;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.web.bind.annotation.RestController;

/** DDD/Clean Architecture guardrails, enforced by ArchUnit (plain API,
 *  no annotation processor, so the rules also run under JUnit Platform
 *  releases newer than the extension). If a rule breaks, the build
 *  fails with the offending class path instead of a silent drift. */
class ArchitectureTest {

  private static JavaClasses classes;

  @BeforeAll
  static void importMainClasses() {
    // Includes the test sources on purpose: the tests themselves must
    // also respect the layering (fakes in application, etc.).
    classes = new ClassFileImporter().importPackages("com.example.demo");
  }

  @Test
  void domainMustNotDependOnFrameworks() {
    noClasses().that().resideInAPackage("..domain..")
        .should().dependOnClassesThat()
        .resideInAnyPackage(
            "org.springframework..",
            "jakarta..",
            "javax..",
            "java.sql..",
            "io.micrometer..",
            "org.slf4j..")
        .because("the domain layer is pure Java (DDD core): JDK + own types only")
        .check(classes);
  }

  @Test
  void domainMustNotKnowApplicationOrAdapters() {
    noClasses().that().resideInAPackage("..domain..")
        .should().dependOnClassesThat()
        .resideInAnyPackage("..application..", "..adapters..", "..infrastructure..")
        .because("dependencies point inward: the domain knows nothing outward")
        .check(classes);
  }

  @Test
  void applicationMustNotDependOnAdaptersWebOrJdbc() {
    noClasses().that().resideInAPackage("..application..")
        .should().dependOnClassesThat()
        .resideInAnyPackage("..adapters..", "jakarta..", "java.sql..")
        .because("use cases orchestrate ports; adapters implement them")
        .check(classes);

    noClasses().that().resideInAPackage("..application..")
        .should().dependOnClassesThat()
        .resideInAPackage("org.springframework.web..")
        .because("no HTTP types cross into the application layer")
        .check(classes);
  }

  @Test
  void noSpringStereotypesInDomainOrApplication() {
    for (String stereotype : new String[] {
        "org.springframework.stereotype.Service",
        "org.springframework.stereotype.Repository",
        "org.springframework.stereotype.Component",
        "org.springframework.web.bind.annotation.RestController"}) {
      noClasses().that().resideInAnyPackage("..domain..", "..application..")
          .should().beAnnotatedWith(stereotype)
          .because("stereotypes live in adapters/infrastructure; layers stay framework-free")
          .check(classes);
    }
  }

  @Test
  void controllersLiveOnlyInAdaptersWeb() {
    classes().that().areAnnotatedWith(RestController.class)
        .should().resideInAPackage("..adapters.web..")
        .because("every HTTP entry point is a web adapter, never domain/application")
        .check(classes);
  }
}
