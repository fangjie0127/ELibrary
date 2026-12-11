package com.example.elibrary;

import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

/**
 * The package boundaries from AGENTS.md, enforced instead of merely documented.
 *
 * <p>These are the only tests in the suite that look at code structure rather than observable
 * behaviour. They earn that exception because nothing else stops a domain class from importing
 * Spring, or a controller from reaching past its service into a repository — both compile and pass
 * every other test.
 */
@AnalyzeClasses(packages = "com.example.elibrary")
class ArchitectureTest {

    @ArchTest
    static final ArchRule domainShouldNotDependOnSpringOrWeb =
            noClasses().that().resideInAPackage("..domain..")
                    .should().dependOnClassesThat()
                    .resideInAnyPackage("org.springframework..", "..web..")
                    .because("the domain model must compile and be testable without a framework");

    @ArchTest
    static final ArchRule commonErrorShouldNotDependOnWeb =
            noClasses().that().resideInAPackage("..common.error..")
                    .should().dependOnClassesThat()
                    .resideInAPackage("..common.web..")
                    .because("HTTP concerns must not leak into the error model");

    @ArchTest
    static final ArchRule controllersShouldNotDependOnRepositories =
            noClasses().that().haveSimpleNameEndingWith("Controller")
                    .should().dependOnClassesThat()
                    .haveSimpleNameEndingWith("Repository")
                    .because("controllers talk to application services only");
}
