export class ApiError extends Error {
  constructor(
    public status: number,
    message: string,
    public correlationId?: string,
  ) {
    super(message);
  }
}
export async function api<T>(path: string, init?: RequestInit): Promise<T> {
  const response = await fetch(path, {
    ...init,
    credentials: "same-origin",
    headers: { Accept: "application/json", ...init?.headers },
  });
  if (!response.ok) {
    const body = await response.json().catch(() => ({}));
    throw new ApiError(
      response.status,
      body.detail ?? body.code ?? "The server could not complete this request.",
      body.correlationId ?? response.headers.get("X-Correlation-ID"),
    );
  }
  return response.status === 204 ? (undefined as T) : response.json();
}
export type Session = {
  authenticated: boolean;
  csrfToken: string;
  csrfHeader: string;
  loginUrl: string;
};

export async function pdfApi(path: string, body: unknown): Promise<Blob> {
  const session = await api<Session>("/api/v1/auth/session");
  const response = await fetch(path, {
    method: "POST",
    credentials: "same-origin",
    headers: {
      Accept: "application/pdf",
      "Content-Type": "application/json",
      [session.csrfHeader]: session.csrfToken,
    },
    body: JSON.stringify(body),
  });
  if (!response.ok) {
    const error = await response.json().catch(() => ({}));
    throw new ApiError(
      response.status,
      error.detail ?? "The PDF could not be generated.",
      error.correlationId,
    );
  }
  return response.blob();
}
export type Tenant = {
  id: string;
  code: string;
  name: string;
  status: string;
  deploymentType: string;
  scope: string;
};
export type Profile = {
  id: string;
  tenantId: string;
  name: string;
  country: string;
  currency: string;
  timeZone: string;
  version: number;
  industry: string | null;
  state: string | null;
  address: string | null;
  email: string | null;
  phone: string | null;
  website: string | null;
  defaultLanguage: string;
  logoType: string | null;
  logoBase64: string | null;
};

export async function writeApi<T>(
  path: string,
  body: unknown,
  method = "POST",
): Promise<T> {
  const session = await api<Session>("/api/v1/auth/session");
  return api<T>(path, {
    method,
    headers: {
      "Content-Type": "application/json",
      [session.csrfHeader]: session.csrfToken,
    },
    body: JSON.stringify(body),
  });
}

export async function downloadCsv(
  path: string,
  filename: string,
): Promise<void> {
  const response = await fetch(path, {
    credentials: "same-origin",
    headers: { Accept: "text/csv" },
  });
  if (!response.ok) {
    const problem = await response.json().catch(() => ({}));
    throw new ApiError(
      response.status,
      problem.detail ?? "The export could not be completed.",
      problem.correlationId,
    );
  }
  if (!response.headers.get("Content-Type")?.includes("text/csv"))
    throw new ApiError(502, "The server did not return a CSV file.");
  const url = URL.createObjectURL(await response.blob());
  const anchor = document.createElement("a");
  anchor.href = url;
  anchor.download = filename;
  try {
    document.body.appendChild(anchor);
    anchor.click();
  } finally {
    anchor.remove();
    URL.revokeObjectURL(url);
  }
}
