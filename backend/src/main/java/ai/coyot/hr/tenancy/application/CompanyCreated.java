package ai.coyot.hr.tenancy.application;

import java.util.UUID;

/** Published inside the transaction that creates a company, so other modules can add their defaults. */
public record CompanyCreated(UUID companyId) {
}
