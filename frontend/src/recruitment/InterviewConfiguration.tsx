import { useState } from "react";
import { useMutation } from "@tanstack/react-query";
import { writeApi } from "../api";
import { ErrorState, Loading } from "../components";
import { Field } from "../people/EmployeeForms";
import { Text, Select, endpoint, useDefinitions, val } from "./shared";
import type { Definition, Scorecard } from "./types";
export function InterviewConfiguration({ tenantId }: { tenantId: string }) {
  const definitions = useDefinitions(tenantId);
  const [kind, setKind] = useState("SCORECARD"),
    [editing, setEditing] = useState<Definition | null | undefined>();
  return (
    <section className="panel">
      <h2>Interview rounds and scorecards</h2>
      <p>
        Each round freezes a published scorecard. Revisions apply to new
        interviews; existing evaluations keep their original criteria and scale.
      </p>
      <div className="button-row">
        {["SCORECARD", "ROUND"].map((k) => (
          <button
            className={kind === k ? "primary" : "secondary"}
            key={k}
            onClick={() => {
              setKind(k);
              setEditing(undefined);
            }}
          >
            {k === "SCORECARD" ? "Scorecards" : "Interview rounds"}
          </button>
        ))}
        <button className="secondary" onClick={() => setEditing(null)}>
          Create {kind.toLowerCase()}
        </button>
      </div>
      {definitions.isPending ? (
        <Loading />
      ) : definitions.error ? (
        <ErrorState error={definitions.error} />
      ) : (
        <ul>
          {definitions.data
            .filter((d) => d.kind === kind)
            .map((d) => (
              <li key={d.versionId}>
                {d.name} · {d.code} v{d.version} ·{" "}
                {d.enabled ? "active" : "inactive"}{" "}
                {!definitions.data.some(
                  (other) => other.id === d.id && other.version > d.version,
                ) && (
                  <button className="text-button" onClick={() => setEditing(d)}>
                    Revise {kind.toLowerCase()}
                  </button>
                )}
              </li>
            ))}
        </ul>
      )}
      {editing !== undefined && (
        <InterviewDefinitionForm
          key={editing?.versionId ?? kind}
          tenantId={tenantId}
          kind={kind}
          prior={editing}
          done={() => {
            setEditing(undefined);
            void definitions.refetch();
          }}
        />
      )}
    </section>
  );
}
function InterviewDefinitionForm({
  tenantId,
  kind,
  prior,
  done,
}: {
  tenantId: string;
  kind: string;
  prior: Definition | null;
  done: () => void;
}) {
  const definitions = useDefinitions(tenantId);
  const [criteria, setCriteria] = useState(
    () =>
      prior?.configuration.scorecard?.criteria ?? [
        { code: "", name: "", weight: 1, commentRequired: true },
      ],
  );
  const [keys, setKeys] = useState(() =>
    criteria.map(() => crypto.randomUUID()),
  );
  const save = useMutation({
    mutationFn: (f: FormData) =>
      writeApi(
        `${endpoint(tenantId)}/definitions${prior ? `/${prior.id}/versions` : ""}`,
        {
          kind,
          code: val(f, "code"),
          name: val(f, "name"),
          effectiveFrom: val(f, "effective"),
          expectedVersion: prior?.version ?? 0,
          configuration:
            kind === "ROUND"
              ? {
                  round: {
                    scorecardVersionId: val(f, "scorecard"),
                    mandatory: f.has("mandatory"),
                  },
                }
              : {
                  scorecard: {
                    minimum: Number(val(f, "minimum")),
                    maximum: Number(val(f, "maximum")),
                    weighted: f.has("weighted"),
                    overallCommentRequired: f.has("overallComment"),
                    criteria,
                    recommendations: val(f, "recommendations")
                      .split(",")
                      .map((s) => s.trim())
                      .filter(Boolean),
                  },
                },
        },
      ),
    onSuccess: done,
  });
  const card: Scorecard | undefined =
    prior?.configuration.scorecard ?? undefined;
  return (
    <form
      className="panel"
      onSubmit={(e) => {
        e.preventDefault();
        save.mutate(new FormData(e.currentTarget));
      }}
    >
      <h3>
        {prior ? "Publish revised" : "Create"} {kind.toLowerCase()}
      </h3>
      <div className="form-grid">
        <Text
          name="code"
          label="Configuration code *"
          initial={prior?.code}
          readOnly={!!prior}
        />
        <Text name="name" label="Configuration name *" initial={prior?.name} />
        <Text name="effective" label="Effective date *" type="date" />
      </div>
      {kind === "ROUND" ? (
        <>
          <Select
            name="scorecard"
            label="Frozen scorecard version *"
            initial={prior?.configuration.round?.scorecardVersionId}
          >
            {definitions.data
              ?.filter((d) => d.kind === "SCORECARD" && d.enabled)
              .map((d) => (
                <option key={d.versionId} value={d.versionId}>
                  {d.name} v{d.version}
                </option>
              ))}
          </Select>
          <label>
            <input
              name="mandatory"
              type="checkbox"
              defaultChecked={prior?.configuration.round?.mandatory ?? true}
            />{" "}
            Required round completion before selection
          </label>
        </>
      ) : (
        <>
          <div className="form-grid">
            <Text
              name="minimum"
              label="Minimum rating *"
              type="number"
              initial={card?.minimum ?? 0}
            />
            <Text
              name="maximum"
              label="Maximum rating *"
              type="number"
              initial={card?.maximum ?? 5}
            />
            <Text
              name="recommendations"
              label="Recommendations (comma separated) *"
              initial={
                card?.recommendations.join(", ") ?? "PROCEED, HOLD, REJECT"
              }
            />
          </div>
          <label>
            <input
              type="checkbox"
              name="weighted"
              defaultChecked={card?.weighted ?? true}
            />{" "}
            Use weighted average
          </label>
          <label>
            <input
              type="checkbox"
              name="overallComment"
              defaultChecked={card?.overallCommentRequired ?? true}
            />{" "}
            Require overall feedback
          </label>
          <h4>Evaluation criteria</h4>
          {criteria.map((c, index) => (
            <div className="form-grid" key={keys[index]}>
              <Field label={`Criterion ${index + 1} code *`}>
                <input
                  required
                  pattern="[A-Z][A-Z0-9_]{1,39}"
                  maxLength={40}
                  value={c.code}
                  onChange={(e) =>
                    setCriteria(
                      criteria.map((v, i) =>
                        i === index
                          ? { ...v, code: e.target.value.toUpperCase() }
                          : v,
                      ),
                    )
                  }
                />
              </Field>
              <Field label={`Criterion ${index + 1} name *`}>
                <input
                  required
                  maxLength={200}
                  value={c.name}
                  onChange={(e) =>
                    setCriteria(
                      criteria.map((v, i) =>
                        i === index ? { ...v, name: e.target.value } : v,
                      ),
                    )
                  }
                />
              </Field>
              <Field label={`Criterion ${index + 1} weight *`}>
                <input
                  type="number"
                  required
                  min="0.0001"
                  step="0.0001"
                  value={c.weight}
                  onChange={(e) =>
                    setCriteria(
                      criteria.map((v, i) =>
                        i === index
                          ? { ...v, weight: Number(e.target.value) }
                          : v,
                      ),
                    )
                  }
                />
              </Field>
              <label>
                <input
                  type="checkbox"
                  checked={c.commentRequired}
                  onChange={(e) =>
                    setCriteria(
                      criteria.map((v, i) =>
                        i === index
                          ? { ...v, commentRequired: e.target.checked }
                          : v,
                      ),
                    )
                  }
                />{" "}
                Criterion comment required
              </label>
              <button
                className="text-button"
                type="button"
                disabled={criteria.length === 1}
                onClick={() => {
                  setCriteria(criteria.filter((_, i) => i !== index));
                  setKeys(keys.filter((_, i) => i !== index));
                }}
              >
                Remove criterion
              </button>
            </div>
          ))}
          <button
            className="secondary"
            type="button"
            disabled={criteria.length >= 30}
            onClick={() => {
              setCriteria([
                ...criteria,
                { code: "", name: "", weight: 1, commentRequired: true },
              ]);
              setKeys([...keys, crypto.randomUUID()]);
            }}
          >
            Add criterion
          </button>
          <p>
            Every weight must be positive. Unweighted scorecards use weight 1
            for each criterion.
          </p>
        </>
      )}
      {save.error && <ErrorState error={save.error} />}
      <div className="button-row">
        <button className="primary" disabled={save.isPending}>
          Publish interview configuration
        </button>
        <button className="secondary" type="button" onClick={done}>
          Cancel
        </button>
      </div>
    </form>
  );
}
