import { useState } from "react";
import { useMutation } from "@tanstack/react-query";
import { writeApi } from "../api";
import { ErrorState, EmptyState, Loading } from "../components";
import { Field } from "../people/EmployeeForms";
import { formatDate } from "../people/api";
import type { PeopleProps } from "../people/types";
import { Text, endpoint, useDefinitions, val } from "./shared";
import type { Definition, Stage } from "./types";
import { EmailTemplateConfiguration } from "./CandidateCommunications";
import { InterviewConfiguration } from "./InterviewConfiguration";
import { AssessmentConfiguration } from "./Assessments";
export function RecruitmentConfiguration({
  tenantId,
  permissions,
}: PeopleProps) {
  const definitions = useDefinitions(tenantId);
  const [kind, setKind] = useState("SOURCE"),
    [editing, setEditing] = useState<Definition | null | undefined>();
  const [clone, setClone] = useState(false);
  const [activation, setActivation] = useState<Definition>();
  const availability = useMutation({
    mutationFn: (f: FormData) =>
      writeApi(
        `${endpoint(tenantId)}/definitions/versions/${activation!.versionId}/availability`,
        {
          enabled: !activation!.enabled,
          version: activation!.availabilityVersion,
          reason: val(f, "reason"),
        },
      ),
    onSuccess: () => {
      setActivation(undefined);
      void definitions.refetch();
    },
  });
  return (
    <>
      <div className="page-heading">
        <div>
          <div className="eyebrow">RECRUITMENT CONFIGURATION</div>
          <h1>Sources, reasons & pipelines</h1>
          <p className="intro">
            Publish versions without changing the rules already attached to
            applications.
          </p>
        </div>
      </div>
      <div className="button-row">
        {["SOURCE", "HIRING_REASON", "PIPELINE"].map((k) => (
          <button
            key={k}
            className={k === kind ? "primary" : "secondary"}
            onClick={() => {
              setKind(k);
              setEditing(undefined);
              setClone(false);
              setActivation(undefined);
            }}
          >
            {k.replaceAll("_", " ")}
          </button>
        ))}
      </div>
      {permissions.has("notification.email.configure") && (
        <EmailTemplateConfiguration tenantId={tenantId} />
      )}
      {permissions.has("recruitment.configuration.manage") && (
        <InterviewConfiguration tenantId={tenantId} />
      )}
      {permissions.has("recruitment.configuration.manage") && (
        <AssessmentConfiguration tenantId={tenantId} />
      )}
      {permissions.has(
        kind === "PIPELINE"
          ? "recruitment.pipeline.manage"
          : "recruitment.configuration.manage",
      ) && (
        <p>
          <button
            className="primary"
            onClick={() => {
              setClone(false);
              setEditing(null);
            }}
          >
            Create definition
          </button>
        </p>
      )}
      {editing !== undefined && (
        <DefinitionForm
          key={`${editing?.versionId ?? kind}-${clone}`}
          tenantId={tenantId}
          kind={kind}
          prior={editing}
          clone={clone}
          done={() => {
            setEditing(undefined);
            void definitions.refetch();
          }}
        />
      )}
      {activation && (
        <form
          className="panel"
          onSubmit={(e) => {
            e.preventDefault();
            availability.mutate(new FormData(e.currentTarget));
          }}
        >
          <h2>
            {activation.enabled ? "Deactivate" : "Activate"} {activation.name} v
            {activation.version}
          </h2>
          <p>
            Existing applications keep their frozen configuration. Deactivation
            prevents new assignments of this version.
          </p>
          <Text name="reason" label="Availability reason *" />
          {availability.error && <ErrorState error={availability.error} />}
          <div className="button-row">
            <button className="primary" disabled={availability.isPending}>
              Save availability
            </button>
            <button
              type="button"
              className="secondary"
              onClick={() => setActivation(undefined)}
            >
              Cancel
            </button>
          </div>
        </form>
      )}
      {definitions.isPending ? (
        <Loading />
      ) : definitions.error ? (
        <ErrorState error={definitions.error} />
      ) : !definitions.data.some((d) => d.kind === kind) ? (
        <EmptyState title="No definitions">
          Add the recruitment configuration for this organization.
        </EmptyState>
      ) : (
        <section className="panel">
          <div className="table-scroll">
            <table>
              <thead>
                <tr>
                  <th>Definition</th>
                  <th>Version</th>
                  <th>Effective</th>
                  <th>Availability</th>
                  <th>Action</th>
                </tr>
              </thead>
              <tbody>
                {definitions.data
                  .filter((d) => d.kind === kind)
                  .map((d) => (
                    <tr key={d.versionId}>
                      <td>
                        {d.name}
                        <small>{d.code}</small>
                      </td>
                      <td>{d.version}</td>
                      <td>{formatDate(d.effectiveFrom)}</td>
                      <td>{d.enabled ? "Active" : "Inactive"}</td>
                      <td>
                        {permissions.has(
                          kind === "PIPELINE"
                            ? "recruitment.pipeline.manage"
                            : "recruitment.configuration.manage",
                        ) && (
                          <>
                            <button
                              className="text-button"
                              onClick={() => setActivation(d)}
                            >
                              {d.enabled
                                ? "Deactivate version"
                                : "Activate version"}
                            </button>
                            {kind === "PIPELINE" && (
                              <button
                                className="text-button"
                                onClick={() => {
                                  setClone(true);
                                  setEditing(d);
                                }}
                              >
                                Clone pipeline
                              </button>
                            )}
                          </>
                        )}
                        {permissions.has(
                          kind === "PIPELINE"
                            ? "recruitment.pipeline.manage"
                            : "recruitment.configuration.manage",
                        ) &&
                          !definitions.data.some(
                            (other) =>
                              other.id === d.id && other.version > d.version,
                          ) && (
                            <button
                              className="text-button"
                              onClick={() => {
                                setClone(false);
                                setEditing(d);
                              }}
                            >
                              Publish revision
                            </button>
                          )}
                      </td>
                    </tr>
                  ))}
              </tbody>
            </table>
          </div>
        </section>
      )}
    </>
  );
}
function DefinitionForm({
  tenantId,
  kind,
  prior,
  clone = false,
  done,
}: {
  tenantId: string;
  kind: string;
  prior: Definition | null;
  clone?: boolean;
  done: () => void;
}) {
  const [stages, setStages] = useState<Stage[]>(
    prior?.configuration.pipeline?.stages ?? [
      {
        code: "",
        name: "",
        kind: "STANDARD",
        allowedNext: [],
        evaluationRequired: false,
        assessmentRequired: false,
      },
    ],
  );
  const [initial, setInitial] = useState(
    prior?.configuration.pipeline?.initialStage ?? "",
  );
  const [stageKeys, setStageKeys] = useState(() =>
    stages.map(() => crypto.randomUUID()),
  );
  const update = (i: number, value: Partial<Stage>) => {
    if (value.code !== undefined && stages[i].code === initial)
      setInitial(value.code);
    setStages(stages.map((s, index) => (index === i ? { ...s, ...value } : s)));
  };
  const save = useMutation({
    mutationFn: (f: FormData) =>
      writeApi(
        `${endpoint(tenantId)}/definitions${prior && !clone ? `/${prior.id}/versions` : ""}`,
        {
          kind,
          code: val(f, "code"),
          name: val(f, "name"),
          effectiveFrom: val(f, "effective"),
          expectedVersion: clone ? 0 : (prior?.version ?? 0),
          configuration:
            kind === "PIPELINE"
              ? { pipeline: { initialStage: initial, stages } }
              : kind === "HIRING_REASON"
                ? {
                    hiringReason: { replacementRequired: f.has("replacement") },
                  }
                : {},
        },
      ),
    onSuccess: done,
  });
  return (
    <form
      className="panel edit-panel"
      onSubmit={(e) => {
        e.preventDefault();
        save.mutate(new FormData(e.currentTarget));
      }}
    >
      <h2>
        {clone
          ? "Clone pipeline"
          : prior
            ? "Publish revised definition"
            : "New definition"}
      </h2>
      <div className="form-grid">
        <Field label="Code *">
          <input
            name="code"
            required
            pattern="[A-Z][A-Z0-9_]{1,39}"
            maxLength={40}
            defaultValue={clone ? "" : prior?.code}
            readOnly={!!prior && !clone}
          />
        </Field>
        <Text name="name" label="Name *" initial={prior?.name} />
        <Text name="effective" label="Effective from *" type="date" />
      </div>
      {kind === "HIRING_REASON" && (
        <label>
          <input
            name="replacement"
            type="checkbox"
            defaultChecked={
              prior?.configuration.hiringReason?.replacementRequired ?? false
            }
          />{" "}
          Replacement employee is required
        </label>
      )}
      {kind === "PIPELINE" && (
        <>
          <h3>Pipeline stages</h3>
          {stages.map((stage, i) => (
            <div className="panel" key={stageKeys[i]}>
              <div className="form-grid">
                <Field label={`Stage ${i + 1} code *`}>
                  <input
                    required
                    pattern="[A-Z][A-Z0-9_]{1,39}"
                    value={stage.code}
                    onChange={(e) =>
                      update(i, { code: e.target.value.toUpperCase() })
                    }
                  />
                </Field>
                <Field label={`Stage ${i + 1} name *`}>
                  <input
                    required
                    value={stage.name}
                    onChange={(e) => update(i, { name: e.target.value })}
                  />
                </Field>
                <Field label={`Stage ${i + 1} kind *`}>
                  <select
                    value={stage.kind}
                    onChange={(e) => update(i, { kind: e.target.value })}
                  >
                    {[
                      "STANDARD",
                      "HOLD",
                      "REJECTED",
                      "WITHDRAWN",
                      "SELECTED",
                      "OFFER_RELEASED",
                      "OFFER_ACCEPTED",
                      "JOINING_CONFIRMED",
                    ].map((k) => (
                      <option key={k}>{k}</option>
                    ))}
                  </select>
                </Field>
                <Field label={`Stage ${i + 1} next codes`}>
                  <input
                    defaultValue={stage.allowedNext.join(", ")}
                    onChange={(e) =>
                      update(i, {
                        allowedNext: e.target.value
                          .split(",")
                          .map((c) => c.trim().toUpperCase())
                          .filter(Boolean),
                      })
                    }
                  />
                </Field>
              </div>
              <label>
                <input
                  type="checkbox"
                  checked={stage.evaluationRequired}
                  onChange={(e) =>
                    update(i, { evaluationRequired: e.target.checked })
                  }
                />{" "}
                Completed evaluation required
              </label>
              <label>
                <input
                  type="checkbox"
                  checked={stage.assessmentRequired}
                  onChange={(e) =>
                    update(i, { assessmentRequired: e.target.checked })
                  }
                />{" "}
                Completed assessment required
              </label>
              <button
                type="button"
                className="text-button"
                disabled={stages.length === 1}
                onClick={() => {
                  setStages(stages.filter((_, index) => index !== i));
                  setStageKeys(stageKeys.filter((_, index) => index !== i));
                }}
              >
                Remove stage
              </button>
            </div>
          ))}
          <button
            className="secondary"
            type="button"
            disabled={stages.length >= 25}
            onClick={() => {
              setStages([
                ...stages,
                {
                  code: "",
                  name: "",
                  kind: "STANDARD",
                  allowedNext: [],
                  evaluationRequired: false,
                  assessmentRequired: false,
                },
              ]);
              setStageKeys([...stageKeys, crypto.randomUUID()]);
            }}
          >
            Add stage
          </button>
          <Field label="Initial stage *">
            <select
              required
              value={initial}
              onChange={(e) => setInitial(e.target.value)}
            >
              <option value="">Choose initial stage</option>
              {stages
                .filter((s) => s.code && s.kind === "STANDARD")
                .map((s) => (
                  <option key={s.code} value={s.code}>
                    {s.name || s.code}
                  </option>
                ))}
            </select>
          </Field>
          <p className="form-hint">
            Enter allowed next-stage codes separated by commas. Selection, offer
            and joining stages require their protected workflows. Evaluation and
            assessment gates cannot be bypassed by a manual move.
          </p>
        </>
      )}
      {save.error && <ErrorState error={save.error} />}
      <div className="button-row">
        <button className="primary" disabled={save.isPending}>
          Publish version
        </button>
        <button type="button" className="secondary" onClick={done}>
          Cancel
        </button>
      </div>
    </form>
  );
}
