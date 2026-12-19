package ai.coyot.hr.letters.application;

import ai.coyot.hr.audit.AuditLog;
import ai.coyot.hr.employee.application.DocumentService;
import ai.coyot.hr.employee.application.EmployeeException;
import ai.coyot.hr.employee.application.EmployeeService;
import ai.coyot.hr.employee.application.JobService;
import ai.coyot.hr.files.FileStorage;
import ai.coyot.hr.identity.application.UserDirectory;
import ai.coyot.hr.letters.domain.Letter;
import ai.coyot.hr.letters.infrastructure.LetterRepository;
import ai.coyot.hr.notification.MailService;
import ai.coyot.hr.organization.application.CompanySettingsService;
import ai.coyot.hr.organization.application.OrganizationLookup;
import ai.coyot.hr.organization.application.Paged;
import ai.coyot.hr.organization.domain.CompanySettings.DateFormat;
import ai.coyot.hr.tenancy.application.Permission;
import ai.coyot.hr.tenancy.application.TenantContext;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/** Makes letters: fills the wording from the employee's data, builds the PDF, numbers it and keeps it. */
@Service
public class LetterService {

    private static final Logger log = LoggerFactory.getLogger(LetterService.class);
    public static final int MOST_AT_ONCE = 200;

    @Schema(name = "LetterView")
    public record View(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String reference,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LetterKind kind,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID employeeId,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String employeeName,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String employeeNumber,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LocalDate issuedOn,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int templateVersion,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID documentId,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean emailed,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Instant madeAt,
            String madeBy) {
    }

    @Schema(name = "LetterMade")
    public record Made(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String reference,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID documentId,
            /** Email was asked for but could not be sent (the letter itself was made). */
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean emailFailed,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean emailed) {
    }

    @Schema(name = "BulkLetterResult")
    public record BulkResult(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID employeeId,
            String employeeName,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean ok,
            String reference,
            String code,
            String field) {
    }

    /** Everything a letter takes from the database, read before the PDF is built. */
    private record Source(UUID employeeId, String name, String number, String workEmail, UUID legalEntityId,
            String companyName, String address, String letterhead, Map<String, String> values) {
    }

    private final EmployeeService employees;
    private final JobService jobs;
    private final DocumentService documents;
    private final CompanySettingsService settings;
    private final OrganizationLookup organization;
    private final LetterTemplateService templates;
    private final LetterSigningService signing;
    private final LetterRepository letters;
    private final FileStorage files;
    private final MailService mail;
    private final JdbcTemplate jdbc;
    private final AuditLog audit;
    private final UserDirectory users;
    private final TransactionTemplate transaction;
    private final Clock clock;

    LetterService(EmployeeService employees, JobService jobs, DocumentService documents,
            CompanySettingsService settings, OrganizationLookup organization, LetterTemplateService templates,
            LetterSigningService signing, LetterRepository letters, FileStorage files, MailService mail,
            JdbcTemplate jdbc, AuditLog audit, UserDirectory users, TransactionTemplate transaction, Clock clock) {
        this.employees = employees;
        this.jobs = jobs;
        this.documents = documents;
        this.settings = settings;
        this.organization = organization;
        this.templates = templates;
        this.signing = signing;
        this.letters = letters;
        this.files = files;
        this.mail = mail;
        this.jdbc = jdbc;
        this.audit = audit;
        this.users = users;
        this.transaction = transaction;
        this.clock = clock;
    }

    // ----- making -----

    /** The letter as it would be made now, with the number shown as PREVIEW. Nothing is saved. */
    public byte[] preview(UUID employeeId, LetterKind kind, Map<String, String> extras) {
        TenantContext.require(Permission.LETTERS_GENERATE);
        var source = source(employeeId, kind, extras);
        return pdf(kind, source, "PREVIEW", templates_(kind).body());
    }

    /** The wording as typed in the editor, filled with a made-up person. Nothing is saved. */
    public byte[] previewWording(LetterKind kind, String body) {
        TenantContext.require(Permission.LETTERS_TEMPLATES_MANAGE);
        LetterMerge.validate(body, LetterFields.allowed(kind));
        var values = LetterFields.sample(kind);
        var merged = LetterMerge.merge(body, values);
        if (!LetterMerge.printable(merged)) {
            throw new LetterException("letter.script");
        }
        return LetterPdf.render(new LetterPdf.Page(values.get("company.name"), values.get("company.address"), null,
                values.get("signer.name"), values.get("signer.title"), null, null), merged);
    }

    public Made generate(UUID employeeId, LetterKind kind, Map<String, String> extras, boolean email) {
        var scope = TenantContext.require(Permission.LETTERS_GENERATE);
        var source = source(employeeId, kind, extras);
        var template = templates_(kind);
        var today = LocalDate.now(clock);
        var reference = reference(kind, today.getYear());
        var bytes = pdf(kind, source, reference, template.body());
        var generated = documents.addGenerated(employeeId, kind.documentType(), reference, today,
                reference.replace('/', '-') + ".pdf", bytes);
        var emailed = false;
        var emailFailed = false;
        if (email) {
            try {
                if (source.workEmail() == null || source.workEmail().isBlank()) {
                    throw new LetterException("letter.no-email");
                }
                mail.sendWithAttachment(source.workEmail(), label(kind) + " - " + source.companyName(),
                        "Dear " + source.name() + ",\n\nPlease find your " + label(kind).toLowerCase(Locale.ENGLISH)
                                + " attached (reference " + reference + ").\n\n" + source.companyName(),
                        reference.replace('/', '-') + ".pdf", bytes, "application/pdf");
                emailed = true;
            } catch (RuntimeException e) {
                log.warn("A letter was made but its email could not be sent: {}", e.getMessage());
                emailFailed = true;
            }
        }
        var sent = emailed;
        var id = transaction.execute(tx -> {
            var letter = new Letter(employeeId, kind.name(), reference, source.name(), source.number(), today,
                    template.version(), generated.documentId(), generated.fileId(), sent);
            letter.touch(scope.userId(), clock.instant());
            return letters.saveAndFlush(letter).getId();
        });
        return new Made(id, reference, generated.documentId(), emailFailed, emailed);
    }

    /** One letter of the same kind for each person. A person who fails does not stop the others. */
    public List<BulkResult> bulk(LetterKind kind, List<UUID> employeeIds, Map<String, String> extras, boolean email) {
        TenantContext.require(Permission.LETTERS_GENERATE);
        var ids = employeeIds == null ? List.<UUID>of() : employeeIds.stream().distinct().toList();
        if (ids.isEmpty()) {
            throw new LetterException("letter.bulk-empty");
        }
        if (ids.size() > MOST_AT_ONCE) {
            throw new LetterException("letter.bulk-limit");
        }
        var out = new ArrayList<BulkResult>();
        for (var id : ids) {
            try {
                var made = generate(id, kind, extras, email);
                var row = transaction.execute(tx -> letters.findById(made.id()).orElseThrow());
                out.add(new BulkResult(id, row.getEmployeeName(), true, made.reference(), null, null));
            } catch (LetterException e) {
                out.add(new BulkResult(id, nameOf(id), false, null, e.code(), e.field()));
            } catch (EmployeeException e) {
                out.add(new BulkResult(id, nameOf(id), false, null, e.code(), null));
            } catch (AccessDeniedException | ResponseStatusException e) {
                out.add(new BulkResult(id, null, false, null, "letter.not-allowed", null));
            }
        }
        return out;
    }

    // ----- looking -----

    public Paged<View> list(LetterKind kind, UUID employeeId, int page, int size) {
        return list(kind, employeeId, false, page, size);
    }

    private Paged<View> list(LetterKind kind, UUID employeeId, boolean own, int page, int size) {
        if (!own) {
            TenantContext.require(Permission.LETTERS_GENERATE);
            if (employeeId != null) {
                employees.get(employeeId); // must be someone the person may see
            }
        }
        Specification<Letter> filter = (root, query, cb) -> {
            var parts = new ArrayList<jakarta.persistence.criteria.Predicate>();
            if (kind != null) {
                parts.add(cb.equal(root.get("kind"), kind.name()));
            }
            if (employeeId != null) {
                parts.add(cb.equal(root.get("employeeId"), employeeId));
            }
            return cb.and(parts.toArray(new jakarta.persistence.criteria.Predicate[0]));
        };
        return transaction.execute(tx -> {
            var found = letters.findAll(filter, PageRequest.of(page, size,
                    Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"))));
            var ids = new java.util.HashSet<UUID>();
            found.forEach(l -> ids.add(l.getCreatedBy()));
            ids.remove(null);
            var names = ids.isEmpty() ? Map.<UUID, UserDirectory.Person>of() : users.byId(ids);
            var items = found.getContent().stream().map(l -> {
                var who = names.get(l.getCreatedBy());
                return new View(l.getId(), l.getReference(), LetterKind.valueOf(l.getKind()), l.getEmployeeId(),
                        l.getEmployeeName(), l.getEmployeeNumber(), l.getIssuedOn(), l.getTemplateVersionNo(),
                        l.getDocumentId(), l.isEmailed(), l.getCreatedAt(),
                        who == null ? null : (who.fullName() != null ? who.fullName() : who.email()));
            }).toList();
            return new Paged<>(items, found.getTotalElements());
        });
    }

    /** The PDF of a letter. Written to the audit log. */
    public FileStorage.Content download(UUID letterId) {
        TenantContext.require(Permission.LETTERS_GENERATE);
        var found = transaction.execute(tx -> {
            var letter = letters.findById(letterId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
            employees.get(letter.getEmployeeId()); // must be someone the person may see
            audit.recordAccess("Letter", letter.getId(),
                    "letter " + letter.getReference() + " of " + letter.getEmployeeName());
            return letter.getFileId();
        });
        return files.read(found).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    /** The signed-in person's own letters (every letter made for them, as soon as it is made). */
    public Paged<View> mine(int page, int size) {
        return list(null, ownEmployeeId(), true, page, size);
    }

    /** One of the signed-in person's own letters. Written to the audit log. */
    public FileStorage.Content downloadMine(UUID letterId) {
        var me = ownEmployeeId();
        var found = transaction.execute(tx -> {
            var letter = letters.findById(letterId).filter(l -> l.getEmployeeId().equals(me))
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
            audit.recordAccess("Letter", letter.getId(), "own letter " + letter.getReference());
            return letter.getFileId();
        });
        return files.read(found).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    private UUID ownEmployeeId() {
        var scope = TenantContext.current();
        if (scope.tenantId() == null) {
            throw new AccessDeniedException("No active company");
        }
        return employees.me().id();
    }

    // ----- inside -----

    private record Wording(String body, int version) {
    }

    private Wording templates_(LetterKind kind) {
        return transaction.execute(tx -> {
            var t = templates.current(kind);
            return new Wording(t.getBody(), t.getTemplateVersion());
        });
    }

    private String nameOf(UUID employeeId) {
        try {
            return employees.get(employeeId).name();
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static String label(LetterKind kind) {
        return kind.sampleName().replace(" (SAMPLE wording)", "");
    }

    /** Next number for this kind in this year, never reused (a failed letter leaves a gap). */
    private String reference(LetterKind kind, int year) {
        var next = transaction.execute(tx -> jdbc.queryForObject("""
                insert into letter_counters (kind, year, last_number) values (?, ?, 1)
                on conflict (tenant_id, kind, year) do update set last_number = letter_counters.last_number + 1
                returning last_number
                """, Integer.class, kind.name(), year));
        return "%s/%d/%04d".formatted(kind.prefix(), year, next);
    }

    private byte[] pdf(LetterKind kind, Source source, String reference, String body) {
        var sign = signing.signingFor(source.legalEntityId());
        var values = new LinkedHashMap<>(source.values());
        values.put("letter.number", reference);
        values.put("signer.name", sign.name() == null ? "" : sign.name());
        values.put("signer.title", sign.title() == null ? "" : sign.title());
        var merged = LetterMerge.merge(body, values);
        if (!LetterMerge.printable(merged) || !LetterMerge.printable(source.companyName())) {
            throw new LetterException("letter.script");
        }
        var logo = settings.logo().map(FileStorage.Content::bytes).orElse(null);
        var head = source.letterhead() != null && !source.letterhead().isBlank() ? source.letterhead()
                : source.address();
        return LetterPdf.render(new LetterPdf.Page(source.companyName(), head, logo, sign.name(), sign.title(),
                sign.signature(), sign.stamp()), merged);
    }

    private Source source(UUID employeeId, LetterKind kind, Map<String, String> extras) {
        var employee = employees.get(employeeId);
        var job = jobs.get(employeeId).current();
        if (job == null) {
            throw new LetterException("letter.no-job");
        }
        var entity = organization.legalEntity(job.legalEntity().id())
                .orElseThrow(() -> new LetterException("letter.no-job"));
        var format = settings.get().dateFormat();
        var joining = jobs.get(employeeId).dateOfJoining();
        var values = new LinkedHashMap<String, String>();
        values.put("employee.name", employee.name());
        values.put("employee.firstName", employee.firstName());
        values.put("employee.lastName", employee.lastName());
        values.put("employee.number", employee.employeeNumber());
        values.put("employee.email", orEmpty(employee.workEmail()));
        values.put("employee.joiningDate", date(joining, format));
        values.put("employee.employmentType", job.employmentType().name());
        values.put("employee.status", switch (job.employmentStatus()) {
            case ACTIVE -> "Active";
            case ON_NOTICE -> "On notice";
            case EXITED -> "Exited";
        });
        values.put("job.title", job.designation().name());
        values.put("job.department", job.department().name());
        values.put("job.branch", job.branch().name());
        values.put("job.grade", job.grade() == null ? "" : job.grade().name());
        values.put("job.category", job.category() == null ? "" : job.category().name());
        values.put("job.manager", job.reportingManager() == null ? "" : job.reportingManager().name());
        values.put("job.probationEnd", joining != null && job.probationMonths() != null
                ? date(joining.plusMonths(job.probationMonths()), format) : "");
        values.put("company.name", entity.name());
        values.put("company.address", orEmpty(entity.address()));
        values.put("letter.date", date(LocalDate.now(clock), format));
        values.putAll(extraValues(kind, extras, format));
        return new Source(employeeId, employee.name(), employee.employeeNumber(), employee.workEmail(),
                entity.id(), entity.name(), entity.address(), entity.letterhead(), values);
    }

    private static Map<String, String> extraValues(LetterKind kind, Map<String, String> given, DateFormat format) {
        var out = new LinkedHashMap<String, String>();
        var in = given == null ? Map.<String, String>of() : given;
        for (var extra : kind.extras()) {
            var text = in.getOrDefault(extra.key(), "").strip();
            if (text.isEmpty()) {
                if (extra.required()) {
                    throw new LetterException("letter.extra", extra.key());
                }
            } else if (extra.date()) {
                try {
                    text = date(LocalDate.parse(text), format);
                } catch (DateTimeParseException e) {
                    throw new LetterException("letter.extra", extra.key());
                }
            } else if (text.length() > extra.maxLength()) {
                throw new LetterException("letter.extra", extra.key());
            }
            out.put("extra." + extra.key(), text);
        }
        return out;
    }

    static String date(LocalDate value, DateFormat format) {
        if (value == null) {
            return "";
        }
        var pattern = switch (format) {
            case DAY_MONTH_YEAR -> "dd/MM/yyyy";
            case MONTH_DAY_YEAR -> "MM/dd/yyyy";
            case YEAR_MONTH_DAY -> "yyyy-MM-dd";
            case DAY_MONTH_NAME_YEAR -> "d MMMM yyyy";
        };
        return value.format(DateTimeFormatter.ofPattern(pattern, Locale.ENGLISH));
    }

    private static String orEmpty(String value) {
        return value == null ? "" : value;
    }
}
