import styles from "@/app/layout/AppShell.module.css";
import { Monitor, Moon, Sun } from "lucide-react";
import { useEffect, useState } from "react";

export function ThemeSelector() {
  const [theme, setTheme] = useState(() => {
    try {
      return localStorage.getItem("appearance") || "system";
    } catch {
      return "system";
    }
  });
  useEffect(() => {
    const media = window.matchMedia?.("(prefers-color-scheme: dark)");
    function apply() {
      document.documentElement.dataset.theme =
        theme === "system" ? (media?.matches ? "dark" : "light") : theme;
    }
    apply();
    media?.addEventListener("change", apply);
    return () => media?.removeEventListener("change", apply);
  }, [theme]);
  return (
    <label className={styles.themePicker} title="Appearance">
      {theme === "system" ? (
        <Monitor size={17} />
      ) : theme === "dark" ? (
        <Moon size={17} />
      ) : (
        <Sun size={17} />
      )}
      <select
        aria-label="Appearance"
        value={theme}
        onChange={(e) => {
          setTheme(e.target.value);
          try {
            localStorage.setItem("appearance", e.target.value);
          } catch {
            /* Use the in-memory preference when storage is blocked. */
          }
        }}
      >
        <option value="system">System</option>
        <option value="light">Light</option>
        <option value="dark">Dark</option>
      </select>
    </label>
  );
}
