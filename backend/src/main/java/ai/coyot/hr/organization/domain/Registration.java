package ai.coyot.hr.organization.domain;

import ai.coyot.hr.audit.Audited;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;
import org.hibernate.annotations.TenantId;
import org.hibernate.annotations.UuidGenerator;

/** A government registration number of a legal entity. */
@Audited("Registration number")
@Entity
@Table(name = "legal_entity_registrations")
public class Registration {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;
    @TenantId
    private UUID tenantId;
    private UUID legalEntityId;
    private String typeCode;
    private String number;

    protected Registration() {
    }

    public Registration(UUID legalEntityId, String typeCode, String number) {
        this.legalEntityId = legalEntityId;
        this.typeCode = typeCode;
        this.number = number;
    }

    public UUID getLegalEntityId() {
        return legalEntityId;
    }

    public String getTypeCode() {
        return typeCode;
    }

    public String getNumber() {
        return number;
    }
}
