import styles from "@/app/layout/AppShell.module.css";
import { ThemeSelector } from "@/app/layout/ThemeSelector";
import { ArrowLeft, PanelLeft } from "lucide-react";

type Props = {
  title: string;
  showLogin: boolean;
  showWorkspace: boolean;
  toggle: React.RefObject<HTMLButtonElement | null>;
  onToggle: () => void;
  onWorkspace: () => void;
};

export function Header({
  title,
  showLogin,
  showWorkspace,
  toggle,
  onToggle,
  onWorkspace,
}: Props) {
  return (
    <header className={styles.topbar}>
      <button
        ref={toggle}
        className="icon-action"
        title="Toggle navigation"
        aria-label="Toggle navigation"
        onClick={onToggle}
      >
        <PanelLeft size={19} />
      </button>
      {showWorkspace && (
        <button
          className="icon-action"
          title="Workspace"
          aria-label="Workspace"
          onClick={onWorkspace}
        >
          <ArrowLeft size={18} />
        </button>
      )}
      <h2 className="min-w-0 truncate text-sm font-medium" title={title}>
        {title}
      </h2>
      <ThemeSelector />
      {showLogin && (
        <button
          className={styles.mobileLogin}
          onClick={() => location.assign("/oauth2/authorization/keycloak")}
        >
          Sign in
        </button>
      )}
    </header>
  );
}
