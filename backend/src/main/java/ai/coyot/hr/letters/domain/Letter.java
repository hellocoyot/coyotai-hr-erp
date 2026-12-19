package ai.coyot.hr.letters.domain;

import ai.coyot.hr.audit.Audited;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.util.UUID;

/** A letter that was made: its number, the person, and the stored PDF. Never edited. */
@Audited("Letter")
@Entity
@Table(name = "letters")
public class Letter extends LetterRecord {

    private UUID employeeId;
    private String kind;
    private String reference;
    private String employeeName;
    private String employeeNumber;
    private LocalDate issuedOn;
    private int templateVersionNo;
    private UUID documentId;
    private UUID fileId;
    private boolean emailed;

    protected Letter() {
    }

    public Letter(UUID employeeId, String kind, String reference, String employeeName, String employeeNumber,
            LocalDate issuedOn, int templateVersionNo, UUID documentId, UUID fileId, boolean emailed) {
        this.employeeId = employeeId;
        this.kind = kind;
        this.reference = reference;
        this.employeeName = employeeName;
        this.employeeNumber = employeeNumber;
        this.issuedOn = issuedOn;
        this.templateVersionNo = templateVersionNo;
        this.documentId = documentId;
        this.fileId = fileId;
        this.emailed = emailed;
    }

    public UUID getEmployeeId() { return employeeId; }
    public String getKind() { return kind; }
    public String getReference() { return reference; }
    public String getEmployeeName() { return employeeName; }
    public String getEmployeeNumber() { return employeeNumber; }
    public LocalDate getIssuedOn() { return issuedOn; }
    public int getTemplateVersionNo() { return templateVersionNo; }
    public UUID getDocumentId() { return documentId; }
    public UUID getFileId() { return fileId; }
    public boolean isEmailed() { return emailed; }
    public void setEmailed(boolean value) { emailed = value; }
}
