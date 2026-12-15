import type { ReactNode } from "react";
import { AlertCircle, LoaderCircle } from "lucide-react";
import { ApiError } from "./api";

export function Loading({
  children = "Loading your workspace…",
}: {
  children?: ReactNode;
}) {
  return (
    <div className="state" role="status">
      <LoaderCircle className="spin" size={22} />
      <span>{children}</span>
    </div>
  );
}
export function ErrorState({
  error,
  retry,
  title = "We couldn’t load this information",
}: {
  error: Error;
  retry?: () => void;
  title?: string;
}) {
  return (
    <div className="state error" role="alert">
      <AlertCircle size={24} />
      <div>
        <strong>{title}</strong>
        <p>{error.message}</p>
        {error instanceof ApiError && error.correlationId && (
          <small>Reference: {error.correlationId}</small>
        )}
        {retry && (
          <div>
            <button className="secondary" onClick={retry}>
              Try again
            </button>
          </div>
        )}
      </div>
    </div>
  );
}
export function EmptyState({
  title,
  children,
}: {
  title: string;
  children: ReactNode;
}) {
  return (
    <div className="state">
      <div>
        <strong>{title}</strong>
        <p>{children}</p>
      </div>
    </div>
  );
}
export function Status({ value }: { value: string }) {
  return (
    <span
      className={`status ${["ACTIVE", "TRIAL", "UP"].includes(value) ? "positive" : "neutral"}`}
    >
      {value.toLowerCase().replaceAll("_", " ")}
    </span>
  );
}
