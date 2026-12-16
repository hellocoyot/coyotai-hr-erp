package ai.coyot.hr.platform.application;

import ai.coyot.hr.identity.application.UserDirectory;
import ai.coyot.hr.tenancy.application.CompanyService;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/** The only place that works across companies. */
@Service
public class PlatformCompanyService {

    private static final Logger LOG = LoggerFactory.getLogger(PlatformCompanyService.class);

    private final CompanyService companies;
    private final UserDirectory users;

    PlatformCompanyService(CompanyService companies, UserDirectory users) {
        this.companies = companies;
        this.users = users;
    }

    public UUID createCompany(String name, UUID adminId) {
        var id = companies.createCompany(name, adminId);
        LOG.info("platform: user {} created company {}", adminId, id); // audit log arrives in 0.8
        return id;
    }

    public UUID addMember(UUID companyId, String email, String fullName, boolean companyAdmin, UUID adminId) {
        var userId = users.findOrInvite(email, fullName);
        var membershipId = companies.addMember(companyId, userId, companyAdmin, adminId);
        LOG.info("platform: user {} added user {} to company {}", adminId, userId, companyId);
        return membershipId;
    }
}
