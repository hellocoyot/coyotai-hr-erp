package ai.coyot.hr.letters.domain;

import ai.coyot.hr.audit.Audited;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** The wording of one kind of letter for a company. Each save is also kept as a numbered version. */
@Audited("Letter template")
@Entity
@Table(name = "letter_templates")
public class LetterTemplate extends LetterRecord {

    private String kind;
    private String name;
    private String body;
    private int templateVersion;

    public String getKind() { return kind; }
    public void setKind(String value) { kind = value; }
    public String getName() { return name; }
    public void setName(String value) { name = value; }
    public String getBody() { return body; }
    public void setBody(String value) { body = value; }
    public int getTemplateVersion() { return templateVersion; }
    public void setTemplateVersion(int value) { templateVersion = value; }
}
