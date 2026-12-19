package ai.coyot.hr.letters.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.UUID;

/** One saved version of a template. Never changed once written. */
@Entity
@Table(name = "letter_template_versions")
public class LetterTemplateVersion extends LetterRecord {

    private UUID templateId;
    private int versionNo;
    private String name;
    private String body;

    protected LetterTemplateVersion() {
    }

    public LetterTemplateVersion(UUID templateId, int versionNo, String name, String body) {
        this.templateId = templateId;
        this.versionNo = versionNo;
        this.name = name;
        this.body = body;
    }

    public UUID getTemplateId() { return templateId; }
    public int getVersionNo() { return versionNo; }
    public String getName() { return name; }
    public String getBody() { return body; }
}
