"use client";

import { create } from "zustand";
import { persist } from "zustand/middleware";
import { setAccessToken, setOnSessionExpired } from "@/lib/api/client";

export type SessionUser = {
  id: string;
  role: string;
  profileComplete: boolean;
  permissions?: string[];
};

type AuthState = {
  user: SessionUser | null;
  hydrated: boolean;
  setHydrated: (v: boolean) => void;
  setUser: (user: SessionUser | null) => void;
  logout: () => void;
};

export const useAuth = create<AuthState>()(
  persist(
    (set) => ({
      user: null,
      hydrated: false,
      setHydrated: (hydrated) => set({ hydrated }),
      setUser: (user) => set({ user }),
      logout: () => {
        setAccessToken(null);
        set({ user: null });
      },
    }),
    {
      name: "union-auth",
      partialize: (state) => ({ user: state.user }),
      onRehydrateStorage: () => (state) => {
        state?.setHydrated(true);
      },
    },
  ),
);

setOnSessionExpired(() => {
  useAuth.getState().logout();
});
