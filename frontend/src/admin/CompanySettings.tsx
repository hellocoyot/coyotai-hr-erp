import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api, writeApi } from "../api";
import { ErrorState, Loading } from "../components";
import { Field } from "../people/EmployeeForms";
import type { PeopleProps } from "../people/types";
import "./admin.css";

type Setting = {
  definition: {
    key: string;
    category: string;
    label: string;
    description: string;
    type: "INTEGER" | "CHOICE" | "MULTI";
    defaultValue: string;
    allowed: string[];
    min: number | null;
    max: number | null;
  };
  value: string;
  overridden: boolean;
};

export function CompanySettings({ tenantId }: PeopleProps) {
  const path = `/api/v1/tenant/${tenantId}/configuration/settings`;
  const cache = useQueryClient();
  const settings = useQuery({
    queryKey: ["settings", tenantId],
    queryFn: () => api<Setting[]>(path),
  });
  // Only what the person changed; null means "back to the default".
  const [changes, setChanges] = useState<Record<string, string | null>>({});
  const save = useMutation({
    mutationFn: () => writeApi<Setting[]>(path, { values: changes }, "PUT"),
    onSuccess: (saved) => {
      cache.setQueryData(["settings", tenantId], saved);
      setChanges({});
    },
  });
  const set = (key: string, value: string | null) => {
    save.reset();
    setChanges((c) => ({ ...c, [key]: value }));
  };
  return (
    <>
      <div className="eyebrow">ADMINISTRATION</div>
      <h1>Company settings</h1>
      <p className="intro">
        Choices for this company only. A setting you have not changed uses the
        standard value.
      </p>
      {settings.isPending ? (
        <Loading />
      ) : settings.error ? (
        <ErrorState error={settings.error} retry={() => settings.refetch()} />
      ) : (
        <form
          className="panel form-panel"
          onSubmit={(e) => {
            e.preventDefault();
            save.mutate();
          }}
        >
          {settings.data.map(({ definition: d, value, overridden }) => {
            const pending = d.key in changes;
            const current = pending
              ? (changes[d.key] ?? d.defaultValue)
              : value;
            return (
              <div className="setting-row" key={d.key}>
                {d.type === "MULTI" ? (
                  <>
                    <strong>{d.label}</strong>
                    <div className="admin-actions">
                      {d.allowed.map((option) => {
                        const chosen = current.split(",").filter(Boolean);
                        return (
                          <label className="admin-check" key={option}>
                            <input
                              type="checkbox"
                              checked={chosen.includes(option)}
                              onChange={(e) =>
                                set(
                                  d.key,
                                  (e.target.checked
                                    ? [...chosen, option]
                                    : chosen.filter((c) => c !== option)
                                  ).join(","),
                                )
                              }
                            />
                            {option.toUpperCase()}
                          </label>
                        );
                      })}
                    </div>
                  </>
                ) : (
                  <Field label={d.label}>
                    {d.type === "CHOICE" ? (
                      <select
                        value={current}
                        onChange={(e) => set(d.key, e.target.value)}
                      >
                        {d.allowed.map((option) => (
                          <option key={option}>{option}</option>
                        ))}
                      </select>
                    ) : (
                      <input
                        type="number"
                        required
                        min={d.min ?? undefined}
                        max={d.max ?? undefined}
                        value={current}
                        onChange={(e) => set(d.key, e.target.value)}
                      />
                    )}
                  </Field>
                )}
                <p className="admin-hint">
                  {d.category}: {d.description}{" "}
                  {pending
                    ? "Not saved yet."
                    : overridden
                      ? "Changed for this company."
                      : "Standard value."}
                </p>
                {(overridden || pending) && (
                  <button
                    type="button"
                    className="text-button"
                    onClick={() => set(d.key, null)}
                  >
                    Use the standard value
                  </button>
                )}
              </div>
            );
          })}
          {save.error && (
            <ErrorState
              error={save.error}
              title="We couldn’t save the settings"
            />
          )}
          {save.isSuccess && <p role="status">Settings saved.</p>}
          <div className="admin-actions">
            <button
              className="primary"
              disabled={!Object.keys(changes).length || save.isPending}
            >
              Save settings
            </button>
          </div>
        </form>
      )}
    </>
  );
}
