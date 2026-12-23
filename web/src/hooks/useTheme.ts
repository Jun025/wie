import { useCallback, useEffect, useState } from "react";

export type Theme = "dark" | "light";

const KEY = "wie-theme";

function initialTheme(): Theme {
  try {
    const saved = localStorage.getItem(KEY);
    if (saved === "dark" || saved === "light") return saved;
  } catch {
    /* private mode */
  }
  return "dark";
}

// Stamps <html data-theme> and keeps the two <meta>s of index.html in step with it:
// `color-scheme` (the same value index.css declares — `light only`, because plain
// `light` lets Safari's adaptive dark mode recolour the page) and `theme-color`
// (the browser bar = the surface token the header and the player are painted with).
export function applyTheme(theme: Theme): void {
  const root = document.documentElement;
  root.setAttribute("data-theme", theme);
  const meta = (name: string, content: string) => document.querySelector(`meta[name="${name}"]`)?.setAttribute("content", content);
  meta("color-scheme", theme === "light" ? "light only" : "dark");
  meta("theme-color", getComputedStyle(root).getPropertyValue("--color-surface").trim());
}

// Applies the theme and persists it. Theme is a device preference (localStorage
// only) — never sent to the server. ONE instance (App) owns it; the player gets
// it as props, or its toggle would leave App's button showing the old theme.
export function useTheme(): { theme: Theme; toggle: () => void; setTheme: (t: Theme) => void } {
  const [theme, setThemeState] = useState<Theme>(initialTheme);

  useEffect(() => {
    applyTheme(theme);
    try {
      localStorage.setItem(KEY, theme);
    } catch {
      /* ignore */
    }
  }, [theme]);

  const setTheme = useCallback((t: Theme) => setThemeState(t), []);
  const toggle = useCallback(() => setThemeState((t) => (t === "dark" ? "light" : "dark")), []);
  return { theme, toggle, setTheme };
}
