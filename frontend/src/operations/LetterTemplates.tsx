import { useEffect, useState } from "react";
import { useMutation, useQuery } from "@tanstack/react-query";
import { api, writeApi, pdfApi } from "../api";
import { Loading, ErrorState, Status } from "../components";
import { base, useMasters } from "../people/api";
import { Field } from "../people/EmployeeForms";
import type { PeopleProps } from "../people/types";
import { Text, Select, Pager, val } from "../recruitment/shared";

type Appearance = {
  companyAddress: string;
  logoBase64: string | null;
  header: string;
  footer: string;
  title: string;
  body: string;
  signature: string;
  signatoryName: string;
  signatoryDesignation: string;
  fontSize: number;
  paragraphSpacing: number;
};
export type LetterTemplate = {
  id: string;
  versionId: string;
  code: string;
  name: string;
  letterType: string;
  legalEntityId: string;
  language: string;
  version: number;
  status: string;
  rowVersion: number;
  effectiveFrom: string;
  updatedAt: string;
  configuration: { name: string; description: string; appearance: Appearance };
};
type Page<T> = { items: T[]; total: number };
type Editing = {
  mode: "new" | "duplicate" | "revise" | "edit";
  prior?: LetterTemplate;
};
const types = [
  "OFFER_LETTER",
  "APPOINTMENT_LETTER",
  "JOINING_LETTER",
  "WELCOME_LETTER",
  "CONFIRMATION_LETTER",
  "PROMOTION_LETTER",
  "TRANSFER_LETTER",
  "SALARY_REVISION_LETTER",
  "EXPERIENCE_CERTIFICATE",
  "RELIEVING_LETTER",
  "GENERAL_HR_LETTER",
];
const endpoint = (tenant: string) => `${base(tenant)}/hr-letter-templates`;

export function LetterTemplates({ tenantId, permissions }: PeopleProps) {
  const [page, setPage] = useState(0),
    [type, setType] = useState("");
  const [editing, setEditing] = useState<Editing>(),
    [selected, setSelected] = useState<LetterTemplate>();
  const [pdf, setPdf] = useState<Blob | null>(null),
    [url, setUrl] = useState("");
  useEffect(() => {
    if (!pdf) {
      setUrl("");
      return;
    }
    const next = URL.createObjectURL(pdf);
    setUrl(next);
    return () => URL.revokeObjectURL(next);
  }, [pdf]);
  const masters = useMasters(tenantId, permissions.has("organization.view"));
  const list = useQuery({
    queryKey: ["hr-letter-templates", tenantId, page, type],
    staleTime: 0,
    queryFn: () =>
      api<Page<LetterTemplate>>(
        `${endpoint(tenantId)}?page=${page}&type=${type}`,
      ),
  });
  const versions = useQuery({
    queryKey: [
      "hr-letter-versions",
      tenantId,
      selected?.id,
      selected?.rowVersion,
    ],
    queryFn: () =>
      api<LetterTemplate[]>(`${endpoint(tenantId)}/${selected!.id}/versions`),
    enabled: !!selected,
    staleTime: 0,
  });
  const history = useQuery({
    queryKey: [
      "hr-letter-history",
      tenantId,
      selected?.id,
      selected?.rowVersion,
    ],
    queryFn: () =>
      api<
        {
          action: string;
          reason: string;
          created_at: string;
          version: number;
        }[]
      >(`${endpoint(tenantId)}/${selected!.id}/history`),
    enabled: !!selected,
    staleTime: 0,
  });
  const preview = useMutation({
    mutationFn: ({
      template,
      selectionId,
    }: {
      template: LetterTemplate;
      selectionId?: string;
    }) =>
      pdfApi(`${endpoint(tenantId)}/versions/${template.versionId}/preview`, {
        selectionId: selectionId || null,
      }),
    onSuccess: setPdf,
  });
  const action = useMutation({
    mutationFn: ({
      template,
      action,
      reason,
    }: {
      template: LetterTemplate;
      action: string;
      reason: string;
    }) =>
      writeApi<LetterTemplate>(
        `${endpoint(tenantId)}/versions/${template.versionId}/${action}`,
        { version: template.rowVersion, reason },
      ),
    onSuccess: (result) => {
      setSelected(result);
      void list.refetch();
      void versions.refetch();
      void history.refetch();
    },
  });
  const choose = (template: LetterTemplate) => {
    setSelected(template);
    action.reset();
    preview.reset();
    setPdf(null);
  };
  const canEdit = permissions.has("hr.letter.template.update"),
    canCreate = permissions.has("hr.letter.template.create");
  return (
    <>
      <div className="page-heading">
        <div>
          <div className="eyebrow">HR OPERATIONS</div>
          <h1>Letter templates</h1>
          <p className="intro">
            Maintain approved branding and reusable document versions. Published
            content and issued copies retain their original version.
          </p>
        </div>
        {canCreate && (
          <button
            className="primary"
            onClick={() => setEditing({ mode: "new" })}
          >
            Add letter template
          </button>
        )}
      </div>
      <Field label="Letter type filter">
        <select
          value={type}
          onChange={(e) => {
            setType(e.target.value);
            setPage(0);
            setSelected(undefined);
          }}
        >
          <option value="">All letter types</option>
          {types.map((t) => (
            <option key={t}>{t}</option>
          ))}
        </select>
      </Field>
      {editing && (
        <TemplateEditor
          key={`${editing.mode}-${editing.prior?.versionId ?? "new"}`}
          tenantId={tenantId}
          editing={editing}
          masters={masters.data?.["legal-entities"] ?? []}
          done={(result, wantsPreview) => {
            setEditing(undefined);
            if (result) {
              choose(result);
              void list.refetch();
              if (wantsPreview) preview.mutate({ template: result });
            }
          }}
        />
      )}
      {list.isPending ? (
        <Loading />
      ) : list.error ? (
        <ErrorState error={list.error} />
      ) : (
        <section className="panel">
          <div className="table-scroll">
            <table>
              <thead>
                <tr>
                  <th>Template</th>
                  <th>Type / legal entity</th>
                  <th>Language / version</th>
                  <th>Status</th>
                  <th>Updated</th>
                  <th>Actions</th>
                </tr>
              </thead>
              <tbody>
                {list.data.items.map((t) => (
                  <tr key={t.id}>
                    <td>
                      {t.name}
                      <small>{t.code}</small>
                    </td>
                    <td>
                      {t.letterType}
                      <small>
                        {masters.data?.["legal-entities"].find(
                          (e) => e.id === t.legalEntityId,
                        )?.name ?? t.legalEntityId}
                      </small>
                    </td>
                    <td>
                      {t.language} · v{t.version}
                    </td>
                    <td>
                      <Status value={t.status} />
                    </td>
                    <td>{new Date(t.updatedAt).toLocaleDateString()}</td>
                    <td>
                      <button className="text-button" onClick={() => choose(t)}>
                        Review template & versions
                      </button>
                      {canCreate && (
                        <button
                          className="text-button"
                          onClick={() =>
                            setEditing({ mode: "duplicate", prior: t })
                          }
                        >
                          Duplicate template
                        </button>
                      )}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          {list.data.items.length === 0 && (
            <p>No letter templates in your authorized scope.</p>
          )}
          <Pager
            page={page}
            size={25}
            total={list.data.total}
            change={setPage}
          />
        </section>
      )}
      {selected && (
        <section className="panel">
          <div className="panel-heading">
            <h2>
              {selected.name} · v{selected.version}
            </h2>
            <button
              className="text-button"
              onClick={() => {
                setSelected(undefined);
                setPdf(null);
              }}
            >
              Close template
            </button>
          </div>
          <p>
            <Status value={selected.status} /> · Effective{" "}
            {selected.effectiveFrom} · {selected.language}
          </p>
          <p>{selected.configuration.description}</p>
          <p>
            Signatory approved with this template:{" "}
            {selected.configuration.appearance.signatoryName} ·{" "}
            {selected.configuration.appearance.signatoryDesignation}. This is a
            printed signature section, not a digital signature.
          </p>
          <div className="button-row">
            <button
              className="secondary"
              disabled={preview.isPending}
              onClick={() => preview.mutate({ template: selected })}
            >
              Preview saved template
            </button>
            {canEdit && selected.status === "DRAFT" && (
              <button
                className="secondary"
                onClick={() => setEditing({ mode: "edit", prior: selected })}
              >
                Edit draft
              </button>
            )}
            {canEdit &&
              selected.status !== "DRAFT" &&
              versions.data?.[0]?.versionId === selected.versionId && (
                <button
                  className="secondary"
                  onClick={() =>
                    setEditing({ mode: "revise", prior: selected })
                  }
                >
                  Create new draft version
                </button>
              )}
          </div>
          <p>
            Template previews use clearly marked sample data. Actual candidate
            details are previewed under their selection and compensation
            permissions; issued letters are generated by an approved offer.
          </p>
          {permissions.has("hr.letter.template.publish") &&
            selected.status !== "ARCHIVED" && (
              <form
                className="panel"
                key={`action-${selected.versionId}-${selected.rowVersion}`}
                onSubmit={(e) => {
                  e.preventDefault();
                  const f = new FormData(e.currentTarget);
                  action.mutate({
                    template: selected,
                    action: val(f, "action"),
                    reason: val(f, "reason"),
                  });
                }}
              >
                <Select name="action" label="Template action *">
                  {selected.status === "DRAFT" && (
                    <option value="publish">Publish immutable version</option>
                  )}
                  <option value="archive">Archive version</option>
                </Select>
                <Text name="reason" label="Template action reason *" />
                <button className="primary" disabled={action.isPending}>
                  Apply template action
                </button>
              </form>
            )}
          {action.error && <ErrorState error={action.error} />}
          <h3>Version history</h3>
          {versions.error && <ErrorState error={versions.error} />}
          <ul>
            {versions.data?.map((t) => (
              <li key={t.versionId}>
                v{t.version} · {t.status} · {t.effectiveFrom}{" "}
                <button className="text-button" onClick={() => choose(t)}>
                  View version {t.version}
                </button>
              </li>
            ))}
          </ul>
          <h3>Activity history</h3>
          {history.error && <ErrorState error={history.error} />}
          <ul>
            {history.data?.map((h, i) => (
              <li key={i}>
                v{h.version} · {h.action} · {h.reason} ·{" "}
                {new Date(h.created_at).toLocaleString()}
              </li>
            ))}
          </ul>
        </section>
      )}
      {preview.error && <ErrorState error={preview.error} />}{" "}
      {url && (
        <section className="panel">
          <div className="panel-heading">
            <h2>Private letter preview</h2>
            <button className="text-button" onClick={() => setPdf(null)}>
              Close preview
            </button>
          </div>
          <a href={url} download="hr-letter-preview.pdf">
            Download preview PDF
          </a>
          <iframe
            title="Private HR letter PDF preview"
            src={url}
            style={{ width: "100%", height: 650, border: 0 }}
          />
        </section>
      )}
    </>
  );
}

function TemplateEditor({
  tenantId,
  editing,
  masters,
  done,
}: {
  tenantId: string;
  editing: Editing;
  masters: { id: string; name: string }[];
  done: (result?: LetterTemplate, preview?: boolean) => void;
}) {
  const p = editing.prior,
    a = p?.configuration.appearance,
    locked = ["edit", "revise"].includes(editing.mode);
  const [body, setBody] = useState(
    a?.body ??
      "Dear {{candidate.fullName}},\n\n# Employment offer\nWe are pleased to offer the position of {{offer.designation}} with {{company.legalName}}.\nProposed joining date: {{offer.joiningDate}}\nCompensation: {{offer.compensationSummary}}\nPlease respond by {{offer.expiryDate}}.",
  );
  const [logo, setLogo] = useState<string | null>(a?.logoBase64 ?? null),
    [fileError, setFileError] = useState("");
  const variables = useQuery({
    queryKey: ["hr-letter-variables", tenantId],
    queryFn: () => api<string[]>(`${endpoint(tenantId)}/variables`),
  });
  const save = useMutation({
    mutationFn: async ({ f, preview }: { f: FormData; preview: boolean }) => {
      const data = {
        code: val(f, "code"),
        name: val(f, "name"),
        letterType: val(f, "type"),
        legalEntityId: val(f, "entity"),
        language: val(f, "language"),
        effectiveFrom: val(f, "effective"),
        description: val(f, "description"),
        expectedVersion:
          editing.mode === "edit"
            ? p!.rowVersion
            : editing.mode === "revise"
              ? p!.version
              : 0,
        appearance: {
          companyAddress: val(f, "address"),
          logoBase64: logo,
          header: val(f, "header"),
          footer: val(f, "footer"),
          title: val(f, "title"),
          body,
          signature: val(f, "signature"),
          signatoryName: val(f, "signatory"),
          signatoryDesignation: val(f, "signatoryDesignation"),
          fontSize: Number(val(f, "fontSize")),
          paragraphSpacing: Number(val(f, "spacing")),
        },
      };
      const path =
        editing.mode === "edit"
          ? `/versions/${p!.versionId}`
          : editing.mode === "revise"
            ? `/${p!.id}/versions`
            : "";
      return {
        result: await writeApi<LetterTemplate>(
          `${endpoint(tenantId)}${path}`,
          data,
          editing.mode === "edit" ? "PATCH" : "POST",
        ),
        preview,
      };
    },
    onSuccess: ({ result, preview }) => done(result, preview),
  });
  return (
    <form
      className="panel"
      onSubmit={(e) => {
        e.preventDefault();
        const submitter = (e.nativeEvent as SubmitEvent)
          .submitter as HTMLButtonElement | null;
        save.mutate({
          f: new FormData(e.currentTarget),
          preview: submitter?.name === "preview",
        });
      }}
    >
      <h2>
        {editing.mode === "edit"
          ? "Edit template draft"
          : editing.mode === "revise"
            ? "New template version"
            : editing.mode === "duplicate"
              ? "Duplicate letter template"
              : "Create letter template"}
      </h2>
      <h3>General details</h3>
      <div className="form-grid">
        <Field label="Template code *">
          <input
            name="code"
            required
            maxLength={40}
            readOnly={locked}
            defaultValue={editing.mode === "duplicate" ? "" : p?.code}
          />
        </Field>
        <Text name="name" label="Template name *" initial={p?.name} />
        <Field label="Letter type *">
          <select
            name="type"
            required
            value={locked ? p?.letterType : undefined}
            defaultValue={
              locked ? undefined : (p?.letterType ?? "OFFER_LETTER")
            }
            disabled={locked}
          >
            {types.map((t) => (
              <option key={t}>{t}</option>
            ))}
          </select>
          {locked && <input type="hidden" name="type" value={p!.letterType} />}
        </Field>
        <Field label="Legal entity *">
          <select
            name="entity"
            required
            disabled={locked}
            defaultValue={p?.legalEntityId ?? ""}
          >
            <option value="">Choose legal entity</option>
            {masters.map((m) => (
              <option key={m.id} value={m.id}>
                {m.name}
              </option>
            ))}
          </select>
          {locked && (
            <input type="hidden" name="entity" value={p!.legalEntityId} />
          )}
        </Field>
        <Field label="Language *">
          <input
            name="language"
            required
            pattern="[a-z]{2}(-[A-Z]{2})?"
            readOnly={locked}
            defaultValue={p?.language ?? "en"}
          />
        </Field>
        <Text
          name="effective"
          label="Effective date *"
          type="date"
          initial={p?.effectiveFrom ?? new Date().toLocaleDateString("en-CA")}
        />
        <Text
          name="description"
          label="Description"
          required={false}
          initial={p?.configuration.description ?? ""}
        />
      </div>
      <h3>Branding and layout</h3>
      <Text
        name="address"
        label="Company address"
        required={false}
        initial={a?.companyAddress ?? ""}
      />
      <Field label="PNG company logo (optional)">
        <input
          type="file"
          accept="image/png"
          onChange={async (e) => {
            setFileError("");
            const file = e.target.files?.[0];
            if (!file) return;
            if (file.size > 150000) {
              setFileError("Use a PNG smaller than 150 KB.");
              return;
            }
            const reader = new FileReader();
            reader.onload = () => setLogo(String(reader.result).split(",")[1]);
            reader.readAsDataURL(file);
          }}
        />
      </Field>
      {logo && (
        <>
          <img
            alt="Selected template logo"
            src={`data:image/png;base64,${logo}`}
            style={{ maxHeight: 70, maxWidth: 200 }}
          />
          <button
            className="text-button"
            type="button"
            onClick={() => setLogo(null)}
          >
            Remove logo
          </button>
        </>
      )}
      {fileError && <p role="alert">{fileError}</p>}
      <div className="form-grid">
        <Text
          name="header"
          label="Page header"
          required={false}
          initial={a?.header ?? "{{company.legalName}}"}
        />
        <Text
          name="footer"
          label="Page footer"
          required={false}
          initial={a?.footer ?? "Private and confidential"}
        />
        <Text
          name="title"
          label="Document title *"
          initial={a?.title ?? "Offer of employment"}
        />
        <Text
          name="fontSize"
          label="Body font size *"
          type="number"
          initial={a?.fontSize ?? 11}
        />
        <Text
          name="spacing"
          label="Paragraph spacing *"
          type="number"
          initial={a?.paragraphSpacing ?? 6}
        />
      </div>
      <h3>Body and approved variables</h3>
      <p>
        Plain text editor: use a heading, paragraphs or a controlled page break.
        Save before previewing. Templates do not execute HTML, scripts or
        queries.
      </p>
      <div className="button-row">
        <button
          type="button"
          className="secondary"
          onClick={() => setBody((b) => b + "\n# Heading\n")}
        >
          Insert heading
        </button>
        <button
          type="button"
          className="secondary"
          onClick={() => setBody((b) => b + "\n\n")}
        >
          Insert paragraph
        </button>
        <button
          type="button"
          className="secondary"
          onClick={() => setBody((b) => b + "\n[PAGE_BREAK]\n")}
        >
          Insert page break
        </button>
      </div>
      <Field label="Insert approved variable">
        <select
          value=""
          onChange={(e) => {
            if (e.target.value) setBody((b) => b + `{{${e.target.value}}}`);
          }}
        >
          <option value="">Choose variable to insert</option>
          {variables.data?.map((v) => (
            <option key={v}>{v}</option>
          ))}
        </select>
      </Field>
      <Field label="Letter body *">
        <textarea
          required
          maxLength={15000}
          rows={14}
          value={body}
          onChange={(e) => setBody(e.target.value)}
        />
      </Field>
      <h3>Authorized signatory</h3>
      <p>
        Publishing approves the signatory details and exact template content.
        Issued offers freeze this version.
      </p>
      <Text
        name="signature"
        label="Signature section"
        required={false}
        initial={a?.signature ?? "For {{company.legalName}}"}
      />
      <div className="form-grid">
        <Text
          name="signatory"
          label="Signatory name *"
          initial={a?.signatoryName ?? ""}
        />
        <Text
          name="signatoryDesignation"
          label="Signatory designation *"
          initial={a?.signatoryDesignation ?? ""}
        />
      </div>
      {variables.error && <ErrorState error={variables.error} />}{" "}
      {save.error && <ErrorState error={save.error} />}
      <div className="button-row">
        <button className="primary" disabled={save.isPending || !!fileError}>
          Save draft
        </button>
        <button
          className="secondary"
          name="preview"
          disabled={save.isPending || !!fileError}
        >
          Save and preview
        </button>
        <button type="button" className="secondary" onClick={() => done()}>
          Cancel
        </button>
      </div>
    </form>
  );
}
