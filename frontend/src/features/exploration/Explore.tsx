import { useEffect, useRef, useState } from "react";
import { ArrowUpRight, Database, X } from "lucide-react";
import { apiFetch } from "@/lib/http/apiFetch";
import { starters, tables, type Table } from "./portfolio";
import styles from "./Explore.module.css";

type Props = {
  onChoose?: (text: string) => void;
  onExpired?: () => void;
  pending?: boolean;
};

function Columns({
  name,
  onTable,
  onExpired,
}: {
  name: string;
  onTable: (name: string) => void;
  onExpired: () => void;
}) {
  const [schema, setSchema] = useState<Table[]>();
  useEffect(() => {
    const controller = new AbortController();
    async function load() {
      try {
        const response = await apiFetch("/api/v1/schema", {
          signal: controller.signal,
          cache: "no-store",
        });
        if (controller.signal.aborted) return;
        if (response.status === 401 || response.status === 403) {
          onExpired();
          return;
        }
        if (!response.ok) throw Error();
        const data: Table[] = await response.json();
        if (!controller.signal.aborted)
          setSchema(Array.isArray(data) ? data : []);
      } catch {
        if (!controller.signal.aborted) setSchema([]);
      }
    }
    void load();
    return () => controller.abort();
  }, [onExpired]);
  if (!schema) return <p role="status">Reading columns…</p>;
  const table = schema.find(
    (t) => t.name.schema === "public" && t.name.table === name,
  );
  if (!table)
    return (
      <p>
        Columns unavailable. Close and reopen to retry, or continue asking
        questions.
      </p>
    );
  return (
    <>
      <h3>Columns</h3>
      <dl>
        {table.columns.map((column) => {
          const link = table.foreignKeys.find((k) =>
            k.columns.some((pair) => pair.source === column.name),
          );
          const target = link?.target.table;
          return (
            <div key={column.name}>
              <dt>
                <code>{column.name}</code>{" "}
                {table.keys.some(
                  (k) => k.primary && k.columns.includes(column.name),
                ) && <small>Primary key</small>}
              </dt>
              <dd>{column.type}</dd>
              {column.description && <dd>{column.description}</dd>}
              {!!column.allowedValues?.length && (
                <dd>{column.allowedValues.join(" · ")}</dd>
              )}
              {link &&
                target &&
                link.target.schema === "public" &&
                tables.some((t) => t.name === target) && (
                  <dd>
                    <button onClick={() => onTable(target)}>
                      → {target}.
                      {
                        link.columns.find((pair) => pair.source === column.name)
                          ?.target
                      }
                    </button>
                  </dd>
                )}
            </div>
          );
        })}
      </dl>
    </>
  );
}

export function Explore({
  onChoose,
  onExpired,
  pending,
  compact = false,
}: Props & { compact?: boolean }) {
  const drawer = useRef<HTMLDialogElement>(null);
  const [name, setName] = useState<string>();
  const selected = tables.find((t) => t.name === name);
  function show(table: string) {
    setName(table);
    drawer.current?.showModal();
  }
  function change(table: string) {
    setName(table);
    if (drawer.current) drawer.current.scrollTop = 0;
  }
  return (
    <>
      {!compact && (
        <div className={styles.tables}>
          {tables.map((t) => (
            <button key={t.name} onClick={() => show(t.name)}>
              {t.label}
            </button>
          ))}
        </div>
      )}
      <button className={styles.explore} onClick={() => show("orders")}>
        <Database size={15} />
        Explore data
      </button>
      <dialog
        className={styles.drawer}
        ref={drawer}
        onClose={() => setName(undefined)}
        aria-label="Explore data"
      >
        {selected && (
          <>
            <header>
              <select
                aria-label="Table"
                value={name}
                onChange={(e) => change(e.target.value)}
              >
                {tables.map((t) => (
                  <option value={t.name} key={t.name}>
                    {t.label}
                  </option>
                ))}
              </select>
              <button
                aria-label="Close data explorer"
                onClick={() => drawer.current?.close()}
              >
                <X size={20} />
              </button>
            </header>
            <h2>{selected.name}</h2>
            <p>{selected.note}</p>
            <h3>Example</h3>
            <p>{selected.example}</p>
            <h3>Try asking</h3>
            {onChoose ? (
              <button
                className={styles.try}
                disabled={pending}
                onClick={() => {
                  drawer.current?.close();
                  onChoose(selected.question);
                }}
              >
                {selected.question} <ArrowUpRight size={16} />
              </button>
            ) : (
              <p>{selected.question}</p>
            )}
            {onExpired ? (
              <Columns
                name={selected.name}
                onTable={change}
                onExpired={onExpired}
              />
            ) : (
              <p>
                Sign in as an analyst to see live columns and relationships.
              </p>
            )}
          </>
        )}
      </dialog>
    </>
  );
}

export function Starters({ onChoose, pending }: Props) {
  return (
    <div className={styles.starters}>
      {starters.map((s) => (
        <button
          disabled={pending || !onChoose}
          key={s.title}
          onClick={() => onChoose?.(s.question)}
        >
          <strong>
            {s.title}
            {onChoose && <ArrowUpRight size={16} />}
          </strong>
          {s.question}
        </button>
      ))}
    </div>
  );
}

export function FollowUp({
  question,
  onChoose,
  pending,
}: Props & { question: string }) {
  const starter = starters.find((s) => s.question === question);
  return starter ? (
    <button
      className={styles.try}
      disabled={pending}
      onClick={() => onChoose?.(starter.follow)}
    >
      {starter.follow} <ArrowUpRight size={15} />
    </button>
  ) : null;
}
