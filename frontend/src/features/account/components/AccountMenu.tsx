import styles from "@/features/account/components/AccountMenu.module.css";
import type { Session } from "@/features/account/session.types";
import { Check, Copy, Ellipsis, LogOut } from "lucide-react";
import { useEffect, useRef, useState } from "react";

export function AccountMenu({ session }: { session: Session }) {
  const [open, setOpen] = useState(false);
  const [copied, setCopied] = useState(false);
  const trigger = useRef<HTMLButtonElement>(null);
  const root = useRef<HTMLDivElement>(null);
  const name = session.displayName?.trim() || "Account";
  useEffect(() => {
    if (!open) return;
    function outside(e: Event) {
      if (!root.current?.contains(e.target as Node)) setOpen(false);
    }
    document.addEventListener("pointerdown", outside);
    document.addEventListener("focusin", outside);
    return () => {
      document.removeEventListener("pointerdown", outside);
      document.removeEventListener("focusin", outside);
    };
  }, [open]);
  return (
    <div
      className="relative"
      ref={root}
      onKeyDown={(e) => {
        if (open && e.key === "Escape") {
          e.stopPropagation();
          setOpen(false);
          trigger.current?.focus();
        }
      }}
    >
      <button
        ref={trigger}
        className="nav-row"
        aria-expanded={open}
        onClick={() => {
          setOpen(!open);
          setCopied(false);
        }}
      >
        <span className={styles.avatar} aria-hidden>
          {name
            .split(/\s+/)
            .slice(0, 2)
            .map((word) => word[0])
            .join("")
            .toUpperCase()}
        </span>
        <span className="truncate font-medium">{name}</span>
        <Ellipsis size={18} className="ml-auto" />
      </button>
      {open && (
        <section aria-label="Profile" className={styles.profile}>
          <strong>{name}</strong>
          <p>{session.email}</p>
          <p className="mt-4 text-xs">Account ID</p>
          <div className="flex items-center gap-2 text-xs">
            <span className="select-all">{session.id}</span>
            <button
              aria-label={copied ? "Copied" : "Copy account ID"}
              onClick={async () => {
                try {
                  await navigator.clipboard.writeText(session.id);
                  setCopied(true);
                } catch {
                  setCopied(false);
                }
              }}
            >
              {copied ? <Check size={16} /> : <Copy size={16} />}
            </button>
          </div>
          <div
            className={`${styles.roleList} my-4 flex flex-wrap gap-2 text-xs`}
          >
            {session.analyst && <span>Analyst</span>}
            {session.administrator && <span>Administrator</span>}
          </div>
          <form action="/api/v1/logout" method="post">
            <input type="hidden" name="_csrf" value={session.csrfToken} />
            <button className="nav-row">
              <LogOut size={16} />
              Sign out
            </button>
          </form>
        </section>
      )}
    </div>
  );
}
