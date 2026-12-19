package ai.coyot.hr.letters.domain;

import ai.coyot.hr.audit.Audited;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.UUID;

/** Who signs the letters of one legal company, with the signature and stamp pictures. */
@Audited("Letter signing")
@Entity
@Table(name = "letter_signing")
public class LetterSigning extends LetterRecord {

    private UUID legalEntityId;
    private String signerName;
    private String signerTitle;
    private UUID signatureFileId;
    private UUID stampFileId;

    protected LetterSigning() {
    }

    public LetterSigning(UUID legalEntityId) {
        this.legalEntityId = legalEntityId;
    }

    public UUID getLegalEntityId() { return legalEntityId; }
    public String getSignerName() { return signerName; }
    public void setSignerName(String value) { signerName = value; }
    public String getSignerTitle() { return signerTitle; }
    public void setSignerTitle(String value) { signerTitle = value; }
    public UUID getSignatureFileId() { return signatureFileId; }
    public void setSignatureFileId(UUID value) { signatureFileId = value; }
    public UUID getStampFileId() { return stampFileId; }
    public void setStampFileId(UUID value) { stampFileId = value; }
}
