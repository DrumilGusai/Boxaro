import axios, { AxiosError, InternalAxiosRequestConfig } from "axios";
import type { AuthResponse, ProblemDetail } from "./types";

const ACCESS_KEY = "boxaro_access_token";
const REFRESH_KEY = "boxaro_refresh_token";
const USER_KEY = "boxaro_user";

export const tokenStore = {
  getAccessToken: () => sessionStorage.getItem(ACCESS_KEY),
  getRefreshToken: () => sessionStorage.getItem(REFRESH_KEY),
  setTokens: (accessToken: string, refreshToken: string) => {
    sessionStorage.setItem(ACCESS_KEY, accessToken);
    sessionStorage.setItem(REFRESH_KEY, refreshToken);
  },
  setUser: (user: unknown) => {
    sessionStorage.setItem(USER_KEY, JSON.stringify(user));
  },
  getUser: <T>(): T | null => {
    const raw = sessionStorage.getItem(USER_KEY);
    if (!raw) return null;
    try {
      return JSON.parse(raw) as T;
    } catch {
      return null;
    }
  },
  clear: () => {
    sessionStorage.removeItem(ACCESS_KEY);
    sessionStorage.removeItem(REFRESH_KEY);
    sessionStorage.removeItem(USER_KEY);
  },
};

export const api = axios.create({
  baseURL: "/api/v1",
  headers: {
    "Content-Type": "application/json",
  },
});

interface RetryConfig extends InternalAxiosRequestConfig {
  _retried?: boolean;
}

let refreshPromise: Promise<string> | null = null;

async function refreshAccessToken(): Promise<string> {
  const refreshToken = tokenStore.getRefreshToken();
  if (!refreshToken) {
    throw new Error("No refresh token");
  }
  const { data } = await axios.post<AuthResponse>("/api/v1/auth/refresh", {
    refreshToken,
  });
  tokenStore.setTokens(data.accessToken, data.refreshToken);
  tokenStore.setUser(data.user);
  return data.accessToken;
}

api.interceptors.request.use((cfg) => {
  const token = tokenStore.getAccessToken();
  if (token) {
    cfg.headers.Authorization = `Bearer ${token}`;
  }
  return cfg;
});

api.interceptors.response.use(
  (res) => res,
  async (error: AxiosError) => {
    const cfg = error.config as RetryConfig | undefined;
    const isAuthCall = cfg?.url?.startsWith("/auth/") || cfg?.url === "/signup";
    if (error.response?.status === 401 && cfg && !cfg._retried && !isAuthCall) {
      cfg._retried = true;
      try {
        if (!refreshPromise) {
          refreshPromise = refreshAccessToken().finally(() => {
            refreshPromise = null;
          });
        }
        const newToken = await refreshPromise;
        cfg.headers.Authorization = `Bearer ${newToken}`;
        return api(cfg);
      } catch {
        tokenStore.clear();
        window.location.href = "/login";
        return Promise.reject(error);
      }
    }
    return Promise.reject(error);
  }
);

export function extractErrorMessage(err: unknown): string {
  if (axios.isAxiosError(err)) {
    const pd = err.response?.data as ProblemDetail | undefined;
    if (pd?.errors && Object.keys(pd.errors).length > 0) {
      return Object.entries(pd.errors)
        .map(([k, v]) => `${k}: ${v}`)
        .join("; ");
    }
    if (pd?.detail) return pd.detail;
    if (pd?.title) return pd.title;
    return err.message;
  }
  if (err instanceof Error) return err.message;
  return "Unexpected error";
}
