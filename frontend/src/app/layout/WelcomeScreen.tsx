import { Explore, Starters } from "@/features/exploration/Explore";
import styles from "@/app/layout/AppShell.module.css";
import { ChartNoAxesCombined } from "lucide-react";
import type { ReactNode } from "react";

export function WelcomeScreen({
  children,
  ...props
}: {
  children: ReactNode;
  onChoose?: (text: string) => void;
  onExpired?: () => void;
  pending?: boolean;
}) {
  return (
    <section className={styles.welcome}>
      <ChartNoAxesCombined size={34} className="mx-auto text-primary" />
      <h1>What would you like to analyze?</h1>
      <p>
        Explore an Indian e-commerce business with 25,000 orders across six
        states.
      </p>
      <p className="hint">
        Synthetic data · December 2024 – November 2026 · India time
      </p>
      <Explore {...props} />
      {children}
      <Starters {...props} />
    </section>
  );
}
