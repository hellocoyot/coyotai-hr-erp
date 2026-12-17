package ai.coyot.hr.organization.domain;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import ai.coyot.hr.audit.Audited;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

@Audited("Legal company")
@Entity
@Table(name = "legal_entities")
public class LegalEntity extends OrganizationRecord {

    @JdbcTypeCode(SqlTypes.CHAR)
    private String countryCode;
    @JdbcTypeCode(SqlTypes.CHAR)
    private String currency;
    private short fiscalYearStartMonth;
    private String language;
    private String address;
    private String letterhead;

    public void update(String countryCode, String currency, int fiscalYearStartMonth, String language,
            String address, String letterhead) {
        this.countryCode = countryCode;
        this.currency = currency;
        this.fiscalYearStartMonth = (short) fiscalYearStartMonth;
        this.language = language;
        this.address = address;
        this.letterhead = letterhead;
    }

    public String getCountryCode() {
        return countryCode;
    }

    public String getCurrency() {
        return currency;
    }

    public int getFiscalYearStartMonth() {
        return fiscalYearStartMonth;
    }

    public String getLanguage() {
        return language;
    }

    public String getAddress() {
        return address;
    }

    public String getLetterhead() {
        return letterhead;
    }
}
