import { useEffect, useState } from "react";
import { ApiError } from "./api";

type Page<T> =
  | { status: "loading" }
  | { status: "ready"; data: T }
  | { status: "error"; code?: number };

export function usePage<T>(load: () => Promise<T>) {
  const [page, setPage] = useState<Page<T>>({ status: "loading" });

  useEffect(() => {
    let active = true;
    load()
      .then((data) => {
        if (active) setPage({ status: "ready", data });
      })
      .catch((error: unknown) => {
        if (!active) return;
        const code = error instanceof ApiError ? error.status : undefined;
        if (code === 401) {
          window.location.replace("/");
          return;
        }
        setPage({ status: "error", code });
      });
    return () => {
      active = false;
    };
  }, [load]);

  return page;
}
