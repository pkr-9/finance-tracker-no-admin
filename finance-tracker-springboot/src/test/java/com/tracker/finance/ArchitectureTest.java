package com.tracker.finance;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

@AnalyzeClasses(packages = "com.tracker.finance", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {
    @ArchTest static final ArchRule privacyApiUsesApplication = noClasses().that().resideInAPackage("..privacy.api..")
            .should().dependOnClassesThat().resideInAnyPackage("org.springframework.jdbc..", "..privacy.infrastructure..");
    @ArchTest static final ArchRule privacyApplicationUsesPorts = noClasses().that().resideInAPackage("..privacy.application..")
            .should().dependOnClassesThat().resideInAnyPackage("org.springframework.jdbc..", "..privacy.infrastructure..");
    @ArchTest static final ArchRule privacyDatesStayIndependent = noClasses().that().resideInAPackage("..privacy.domain..")
            .should().dependOnClassesThat().resideInAnyPackage("org.springframework..", "..privacy.api..", "..privacy.application..", "..privacy.infrastructure..");
    @ArchTest static final ArchRule supportApiUsesApplication = noClasses().that().resideInAPackage("..support.api..")
            .should().dependOnClassesThat().resideInAnyPackage("org.springframework.jdbc..", "..support.infrastructure..");
    @ArchTest static final ArchRule supportApplicationUsesPorts = noClasses().that().resideInAPackage("..support.application..")
            .should().dependOnClassesThat().resideInAnyPackage("org.springframework.jdbc..", "..support.infrastructure..");
    @ArchTest static final ArchRule supportPolicyStaysIndependent = noClasses().that().resideInAPackage("..support.domain..")
            .should().dependOnClassesThat().resideInAnyPackage("org.springframework..", "..support.api..", "..support.application..", "..support.infrastructure..");
    @ArchTest static final ArchRule notificationApiUsesApplication = noClasses().that().resideInAPackage("..notification.api..")
            .should().dependOnClassesThat().resideInAnyPackage("org.springframework.jdbc..", "..notification.infrastructure..");
    @ArchTest static final ArchRule notificationApplicationUsesPorts = noClasses().that().resideInAPackage("..notification.application..")
            .should().dependOnClassesThat().resideInAnyPackage("org.springframework.jdbc..", "..notification.infrastructure..");
    @ArchTest static final ArchRule notificationPolicyStaysIndependent = noClasses().that().resideInAPackage("..notification.domain..")
            .should().dependOnClassesThat().resideInAnyPackage("org.springframework..", "..notification.api..", "..notification.application..", "..notification.infrastructure..");
    @ArchTest static final ArchRule importApiUsesApplication = noClasses().that().resideInAPackage("..dataexchange.api..")
            .should().dependOnClassesThat().resideInAnyPackage("org.springframework.jdbc..", "..dataexchange.infrastructure..");
    @ArchTest static final ArchRule importApplicationUsesPorts = noClasses().that().resideInAPackage("..dataexchange.application..")
            .should().dependOnClassesThat().resideInAnyPackage("org.springframework.jdbc..", "..dataexchange.infrastructure..", "..ledger.infrastructure..", "..household.infrastructure..");
    @ArchTest static final ArchRule csvNormalizationStaysIndependent = noClasses().that().resideInAPackage("..dataexchange.domain..")
            .should().dependOnClassesThat().resideInAnyPackage("org.springframework..", "..dataexchange.application..", "..dataexchange.infrastructure..", "..dataexchange.api..");
    @ArchTest static final ArchRule freelanceApiUsesApplication = noClasses().that().resideInAPackage("..freelance.api..")
            .should().dependOnClassesThat().resideInAnyPackage("org.springframework.jdbc..", "..freelance.infrastructure..");
    @ArchTest static final ArchRule freelanceApplicationUsesPorts = noClasses().that().resideInAPackage("..freelance.application..")
            .should().dependOnClassesThat().resideInAnyPackage("org.springframework.jdbc..", "..freelance.infrastructure..", "..ledger.infrastructure..");
    @ArchTest static final ArchRule freelanceMathStaysIndependent = noClasses().that().resideInAPackage("..freelance.domain..")
            .should().dependOnClassesThat().resideInAnyPackage("org.springframework..", "jakarta.persistence..", "..freelance.application..", "..freelance.infrastructure..", "..freelance.api..");
    @ArchTest static final ArchRule householdApiUsesApplication = noClasses().that().resideInAPackage("..household.api..")
            .should().dependOnClassesThat().resideInAnyPackage("org.springframework.jdbc..", "..household.infrastructure..");
    @ArchTest static final ArchRule householdApplicationUsesPorts = noClasses().that().resideInAPackage("..household.application..")
            .should().dependOnClassesThat().resideInAnyPackage("org.springframework.jdbc..", "..household.infrastructure..", "..ledger.infrastructure..");
    @ArchTest static final ArchRule householdMathStaysIndependent = noClasses().that().resideInAPackage("..household.domain..")
            .should().dependOnClassesThat().resideInAnyPackage("org.springframework..", "jakarta.persistence..", "..household.application..", "..household.infrastructure..", "..household.api..");
    @ArchTest static final ArchRule recurringApiUsesApplication = noClasses().that().resideInAPackage("..recurring.api..")
            .should().dependOnClassesThat().resideInAnyPackage("org.springframework.jdbc..", "..recurring.infrastructure..", "..recurringexpense..");
    @ArchTest static final ArchRule recurringApplicationUsesPorts = noClasses().that().resideInAPackage("..recurring.application..")
            .should().dependOnClassesThat().resideInAnyPackage("org.springframework.jdbc..", "..recurring.infrastructure..", "..ledger.infrastructure..", "..recurringexpense..");
    @ArchTest static final ArchRule recurringCalendarStaysIndependent = noClasses().that().resideInAPackage("..recurring.domain..")
            .should().dependOnClassesThat().resideInAnyPackage("org.springframework..", "jakarta.persistence..", "..recurring.application..", "..recurring.infrastructure..", "..recurring.api..");
    @ArchTest static final ArchRule budgetApiUsesApplication = noClasses().that().resideInAPackage("..budget.api..")
            .should().dependOnClassesThat().resideInAnyPackage("org.springframework.jdbc..", "..budget.infrastructure..", "..ledger.infrastructure..");
    @ArchTest static final ArchRule monthlyBudgetApplicationUsesPorts = noClasses().that().resideInAPackage("..budget.application..")
            .should().dependOnClassesThat().resideInAnyPackage("org.springframework.jdbc..", "..budget.infrastructure..", "..ledger.infrastructure..", "..budget.service..", "..budget.controller..");
    @ArchTest static final ArchRule budgetMathStaysIndependent = noClasses().that().resideInAPackage("..budget.domain..")
            .should().dependOnClassesThat().resideInAnyPackage("org.springframework..", "jakarta.persistence..", "..budget.application..", "..budget.infrastructure..", "..budget.api..");
    @ArchTest static final ArchRule reportsUseLedgerPorts = noClasses().that().resideInAPackage("..reporting..")
            .should().dependOnClassesThat().resideInAnyPackage("org.springframework.jdbc..", "..ledger.infrastructure..", "..analytics..");
    @ArchTest static final ArchRule reportingApiUsesApplication = noClasses().that().resideInAPackage("..reporting.api..")
            .should().dependOnClassesThat().resideInAnyPackage("..reporting.infrastructure..", "..ledger.infrastructure..");
    @ArchTest static final ArchRule ledgerApiDoesNotUsePersistence = noClasses().that().resideInAPackage("..ledger.api..")
            .should().dependOnClassesThat().resideInAnyPackage("org.springframework.jdbc..", "..ledger.infrastructure..");
    @ArchTest static final ArchRule ledgerRulesDoNotUseInfrastructure = noClasses().that().resideInAPackage("..ledger.domain..")
            .should().dependOnClassesThat().resideInAnyPackage("org.springframework..", "..ledger.infrastructure..", "..ledger.api..");
    @ArchTest static final ArchRule featuresUseLedgerPorts = noClasses().that().resideOutsideOfPackage("..ledger..")
            .should().dependOnClassesThat().resideInAPackage("..ledger.infrastructure..");
    @ArchTest static final ArchRule workspaceApiDoesNotUsePersistence = noClasses().that().resideInAPackage("..workspace.api..")
            .should().dependOnClassesThat().resideInAnyPackage("org.springframework.jdbc..", "..workspace.infrastructure..");
    @ArchTest static final ArchRule workspacePolicyDoesNotUseInfrastructure = noClasses().that().resideInAPackage("..workspace.domain..")
            .should().dependOnClassesThat().resideInAnyPackage("org.springframework..", "..workspace.infrastructure..", "..workspace.api..");
    @ArchTest static final ArchRule identityApiDoesNotUsePersistence = noClasses().that().resideInAPackage("..identity.api..")
            .should().dependOnClassesThat().resideInAnyPackage("org.springframework.jdbc..", "..identity.infrastructure..");
    @ArchTest static final ArchRule identityPolicyDoesNotUseInfrastructure = noClasses().that().resideInAPackage("..identity.domain..")
            .should().dependOnClassesThat().resideInAnyPackage("org.springframework..", "jakarta.persistence..", "..identity.infrastructure..", "..identity.api..");
    @ArchTest static final ArchRule platformApiDoesNotUsePersistence = noClasses().that().resideInAPackage("..platform.api..")
            .should().dependOnClassesThat().resideInAnyPackage("org.springframework.jdbc..", "..platform.infrastructure..");
    @ArchTest static final ArchRule applicationPortsDoNotUseJdbc = noClasses().that().resideInAPackage("..platform.application..")
            .should().dependOnClassesThat().resideInAnyPackage("org.springframework.jdbc..", "..platform.infrastructure..");
    @ArchTest static final ArchRule domainDoesNotUseInfrastructure = noClasses().that().resideInAPackage("..platform.domain..")
            .should().dependOnClassesThat().resideInAnyPackage("org.springframework..", "jakarta.persistence..", "..platform.infrastructure..", "..platform.api..");
    @ArchTest static final ArchRule controllersUseServices = noClasses().that().resideInAPackage("..api..")
            .should().dependOnClassesThat().haveSimpleNameEndingWith("Repository");
    @ArchTest static final ArchRule servicesDoNotUseControllers = noClasses().that().resideInAPackage("..application..")
            .should().dependOnClassesThat().resideInAPackage("..api..");
    @ArchTest static final ArchRule noRetiredPersistenceOrBearerRuntime = noClasses()
            .should().dependOnClassesThat().resideInAnyPackage("jakarta.persistence..", "org.hibernate..", "io.jsonwebtoken..",
                "..modules.analytics..", "..modules.transaction..", "..modules.recurringexpense..", "..modules.user..");
}
