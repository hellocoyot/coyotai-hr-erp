package ai.coyot.hr.letters.application;

import java.util.List;

/**
 * The kinds of letter the engine can make. The other kinds of the requirements list are added here, with their
 * wording, when their features exist (offers and joining in Phase 5, salary in Phase 3, and so on).
 */
public enum LetterKind {
    APPOINTMENT("APT", "Appointment letters", "Appointment letter (SAMPLE wording)",
            List.of(new Extra("pay", false, false, 100)), """
            # APPOINTMENT LETTER

            Ref: {{letter.number}}
            Date: {{letter.date}}

            Dear {{employee.name}},

            We are pleased to appoint you as {{job.title}} in the {{job.department}} department at our {{job.branch}} branch, with effect from {{employee.joiningDate}}. Your employee number is {{employee.number}} and your employment type is {{employee.employmentType}}.
            Pay: {{extra.pay}}

            Your appointment is subject to the policies of {{company.name}} as they apply from time to time. Please sign and return a copy of this letter to confirm that you accept these terms.

            We welcome you to {{company.name}} and wish you a successful career with us.

            Yours sincerely,
            """),
    AGREEMENT("AGR", "Employment agreements", "Employment agreement (SAMPLE wording)",
            List.of(new Extra("endDate", true, false, 0), new Extra("pay", false, false, 100)), """
            # EMPLOYMENT AGREEMENT

            Ref: {{letter.number}}
            Date: {{letter.date}}

            This agreement is made between {{company.name}} ("the Company") and {{employee.name}} ("the Employee"), employee number {{employee.number}}.

            1. Position. The Employee is employed as {{job.title}} in the {{job.department}} department at the {{job.branch}} branch, from {{employee.joiningDate}}.
            2. Type of employment. {{employee.employmentType}}.
            3. End date. {{extra.endDate}}
            4. Pay. {{extra.pay}}
            5. Conduct. The Employee will follow the policies and lawful instructions of the Company.

            Signed for the Company and by the Employee on the date above.

            Yours sincerely,
            """),
    EXPERIENCE("EXP", "Experience certificates", "Experience certificate (SAMPLE wording)",
            List.of(new Extra("lastWorkingDay", true, true, 0)), """
            # EXPERIENCE CERTIFICATE

            Ref: {{letter.number}}
            Date: {{letter.date}}

            To whom it may concern,

            This is to certify that {{employee.name}} (employee number {{employee.number}}) worked with {{company.name}} as {{job.title}} in the {{job.department}} department, from {{employee.joiningDate}} to {{extra.lastWorkingDay}}.

            During this period we found the employee sincere and hardworking. We wish them every success.

            Yours sincerely,
            """),
    NOC("NOC", "NOC", "No-objection certificate (SAMPLE wording)",
            List.of(new Extra("purpose", false, true, 300)), """
            # NO-OBJECTION CERTIFICATE

            Ref: {{letter.number}}
            Date: {{letter.date}}

            To whom it may concern,

            {{company.name}} has no objection to {{employee.name}} (employee number {{employee.number}}), working as {{job.title}} in the {{job.department}} department, for the following purpose: {{extra.purpose}}

            This certificate is issued on request of the employee.

            Yours sincerely,
            """),
    APPRECIATION("APR", "Appreciation letters", "Appreciation letter (SAMPLE wording)",
            List.of(new Extra("message", false, true, 1000)), """
            # LETTER OF APPRECIATION

            Ref: {{letter.number}}
            Date: {{letter.date}}

            Dear {{employee.name}},

            On behalf of {{company.name}}, we thank you for your work as {{job.title}} in the {{job.department}} department.

            {{extra.message}}

            Thank you, and keep up the good work.

            Yours sincerely,
            """);

    /** A value HR types when making the letter: {@code extra.<key>} in the wording. */
    public record Extra(String key, boolean date, boolean required, int maxLength) {
    }

    private final String prefix;
    private final String documentType;
    private final String sampleName;
    private final List<Extra> extras;
    private final String sampleBody;

    LetterKind(String prefix, String documentType, String sampleName, List<Extra> extras, String sampleBody) {
        this.prefix = prefix;
        this.documentType = documentType;
        this.sampleName = sampleName;
        this.extras = extras;
        this.sampleBody = sampleBody.stripIndent().strip() + "\n";
    }

    public String prefix() { return prefix; }
    /** The name of the document type the letter is kept under on the employee's Documents tab. */
    public String documentType() { return documentType; }
    public String sampleName() { return sampleName; }
    public List<Extra> extras() { return extras; }
    public String sampleBody() { return sampleBody; }
}
