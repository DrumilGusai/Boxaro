import React, { createContext, useCallback, useContext, useEffect, useState } from "react";
import { api, tokenStore } from "../api/client";
import type { AuthResponse, Role, UserInfo } from "../api/types";

interface AuthContextValue {
  user: UserInfo | null;
  loading: boolean;
  login: (email: string, password: string) => Promise<void>;
  signup: (payload: {
    companyName: string;
    companySlug?: string;
    currencyCode: string;
    fullName: string;
    email: string;
    password: string;
  }) => Promise<void>;
  acceptInvite: (payload: {
    token: string;
    fullName: string;
    password: string;
  }) => Promise<void>;
  logout: () => Promise<void>;
  hasRole: (...roles: Role[]) => boolean;
}

const AuthContext = createContext<AuthContextValue | null>(null);

export function AuthProvider({ children }: { children: React.ReactNode }) {
  const [user, setUser] = useState<UserInfo | null>(() => tokenStore.getUser<UserInfo>());
  const [loading, setLoading] = useState<boolean>(() => Boolean(tokenStore.getAccessToken()));

  useEffect(() => {
    const token = tokenStore.getAccessToken();
    if (!token) {
      setLoading(false);
      return;
    }
    api
      .get<UserInfo>("/auth/me")
      .then((res) => {
        tokenStore.setUser(res.data);
        setUser(res.data);
      })
      .catch(() => {
        tokenStore.clear();
        setUser(null);
      })
      .finally(() => setLoading(false));
  }, []);

  const applyAuth = useCallback((res: AuthResponse) => {
    tokenStore.setTokens(res.accessToken, res.refreshToken);
    tokenStore.setUser(res.user);
    setUser(res.user);
  }, []);

  const login = useCallback(
    async (email: string, password: string) => {
      const { data } = await api.post<AuthResponse>("/auth/login", { email, password });
      applyAuth(data);
    },
    [applyAuth]
  );

  const signup = useCallback(
    async (payload: {
      companyName: string;
      companySlug?: string;
      currencyCode: string;
      fullName: string;
      email: string;
      password: string;
    }) => {
      const { data } = await api.post<AuthResponse>("/signup", payload);
      applyAuth(data);
    },
    [applyAuth]
  );

  const acceptInvite = useCallback(
    async (payload: { token: string; fullName: string; password: string }) => {
      const { data } = await api.post<AuthResponse>("/users/invites/accept", payload);
      applyAuth(data);
    },
    [applyAuth]
  );

  const logout = useCallback(async () => {
    const refreshToken = tokenStore.getRefreshToken();
    try {
      await api.post("/auth/logout", { refreshToken });
    } catch {
      // Ignore network errors during logout cleanup
    }
    tokenStore.clear();
    setUser(null);
  }, []);

  const hasRole = useCallback(
    (...roles: Role[]) => Boolean(user && roles.includes(user.role)),
    [user]
  );

  return (
    <AuthContext.Provider value={{ user, loading, login, signup, acceptInvite, logout, hasRole }}>
      {children}
    </AuthContext.Provider>
  );
}

export function useAuth() {
  const ctx = useContext(AuthContext);
  if (!ctx) {
    throw new Error("useAuth must be used inside AuthProvider");
  }
  return ctx;
}
