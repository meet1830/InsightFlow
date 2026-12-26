import styles from "@/app/layout/AppShell.module.css";
import { ChartNoAxesCombined } from "lucide-react";
import type { ReactNode } from "react";

export function WelcomeScreen({ children }: { children: ReactNode }) {
  return (
    <section className={styles.welcome}>
      <ChartNoAxesCombined size={34} className="mx-auto text-primary" />
      <h1>What would you like to analyze?</h1>
      {children}
    </section>
  );
}
