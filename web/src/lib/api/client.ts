// shortcut: hand-written client until backend OpenAPI is stable enough for orval codegen (Q17)
const API = process.env.NEXT_PUBLIC_API_URL ?? "http://localhost:8080";

let accessToken: string | null = null;
let refreshInFlight: Promise<boolean> | null = null;
let onSessionExpired: (() => void) | null = null;

export function setAccessToken(token: string | null) {
  accessToken = token;
}

export function getAccessToken() {
  return accessToken;
}

export function setOnSessionExpired(cb: (() => void) | null) {
  onSessionExpired = cb;
}

export class ApiError extends Error {
  code: string;
  status: number;
  constructor(code: string, message: string, status: number) {
    super(message);
    this.code = code;
    this.status = status;
  }
}

export async function tryRefresh(): Promise<boolean> {
  if (refreshInFlight) return refreshInFlight;
  refreshInFlight = (async () => {
    try {
      const res = await fetch(`${API}/auth/refresh`, {
        method: "POST",
        credentials: "include",
        headers: { "Content-Type": "application/json" },
        body: "{}",
      });
      if (!res.ok) return false;
      const json = await res.json();
      if (!json.ok) return false;
      accessToken = json.data.accessToken;
      return true;
    } catch {
      return false;
    } finally {
      refreshInFlight = null;
    }
  })();
  return refreshInFlight;
}

export async function ensureAccessToken(): Promise<boolean> {
  if (accessToken) return true;
  return tryRefresh();
}

export async function api<T>(path: string, method = "GET", body?: unknown): Promise<T> {
  const doFetch = () =>
    fetch(`${API}${path}`, {
      method,
      credentials: "include",
      headers: {
        ...(body !== undefined ? { "Content-Type": "application/json" } : {}),
        ...(accessToken ? { Authorization: `Bearer ${accessToken}` } : {}),
      },
      body: body !== undefined ? JSON.stringify(body) : undefined,
    });

  let res = await doFetch();
  if (res.status === 401 && !path.startsWith("/auth/")) {
    if (await tryRefresh()) {
      res = await doFetch();
    } else {
      onSessionExpired?.();
    }
  }
  const json = await res.json().catch(() => ({ ok: false, message: res.statusText }));
  if (!res.ok || !json.ok) {
    throw new ApiError(json.code ?? String(res.status), json.message ?? "Request failed", res.status);
  }
  return json.data as T;
}

export async function uploadImage(file: File, purpose: "PROFILE_PHOTO" | "POST_MEDIA"): Promise<string> {
  const { url, tmpKey } = await api<{ url: string; tmpKey: string }>("/media/presign", "POST", {
    purpose,
    contentType: file.type,
    contentLength: file.size,
  });
  const res = await fetch(url, { method: "PUT", headers: { "Content-Type": file.type }, body: file });
  if (!res.ok) throw new ApiError("UPLOAD_FAILED", "Upload failed", res.status);
  return tmpKey;
}

export const apiBase = API;
