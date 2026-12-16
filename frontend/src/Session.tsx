import { createContext, useContext, useEffect, useRef, useState } from "react";
import { Button } from "@/components/ui/button";
type Profile = { username: string; roles: string[]; csrf: string };
type Conversation = { id: string; title: string };
const Identity = createContext<Profile | null>(null);

async function get(path: string) {
  const response = await fetch("/api/v1/" + path, {
    cache: "no-store",
    signal: AbortSignal.timeout(8000),
  });
  if (!response.ok) throw new Error(String(response.status));
  return response.json();
}

function Workspace() {
  const user = useContext(Identity)!;
  const admin = user.roles.includes("ADMIN");
  const analyst = user.roles.includes("ANALYST");
  const path = window.location.pathname;
  const selected = path.match(/^\/workspace\/(\d+)$/)?.[1];
  const administration =
    path === "/admin" || (path === "/" && admin && !analyst);
  const permitted = administration ? admin : analyst;
  const [view, setView] = useState<Conversation[] | string | null>(null);
  useEffect(() => {
    if (!permitted) return;
    let active = true;
    async function load() {
      try {
        const data = await get(
          administration
            ? "admin/summary"
            : selected
              ? "conversations/" + selected
              : "conversations",
        );
        if (active)
          setView(
            administration ? data.sourceStatus : selected ? [data] : data,
          );
      } catch (error) {
        if (!active) return;
        if (error instanceof Error && error.message === "401") {
          window.location.replace("/");
          return;
        }
        setView(
          error instanceof Error && error.message === "404"
            ? "Conversation not found."
            : "Unable to open this page.",
        );
      }
    }
    void load();
    return () => {
      active = false;
    };
  }, [administration, selected, permitted]);
  return (
    <>
      <div className="flex flex-wrap justify-between items-center gap-3">
        <p>
          Signed in as <strong>{user.username}</strong>
        </p>
        <form method="post" action="/api/logout">
          <input type="hidden" name="_csrf" value={user.csrf} />
          <Button type="submit">Sign out</Button>
        </form>
      </div>
      <nav className="my-5 flex gap-6 text-sm underline">
        {analyst && <a href="/workspace">Workspace</a>}
        {admin && <a href="/admin">Administration</a>}
      </nav>
      {permitted ? (
        <>
          <h1 className="mb-4 text-2xl font-semibold">
            {administration
              ? "Administration"
              : selected
                ? "Conversation"
                : "Analytics workspace"}
          </h1>
          {view === null
            ? "Loading…"
            : typeof view === "string"
              ? view
              : view.length === 0
                ? "No conversations yet."
                : view.map((item) => (
                    <div key={item.id} className="rounded-lg bg-slate-50 p-4">
                      {selected ? (
                        item.title
                      ) : (
                        <a className="underline" href={"/workspace/" + item.id}>
                          {item.title}
                        </a>
                      )}
                    </div>
                  ))}
        </>
      ) : (
        <p>Access denied. Contact your administrator.</p>
      )}
    </>
  );
}

export function Session() {
  const [user, setUser] = useState<Profile | "loading" | "offline" | null>(
    "loading",
  );
  // Strict Mode replays effects. Concurrent initial requests could initialize
  // two different CSRF tokens for the same session.
  const profileRequest = useRef<Promise<Profile> | null>(null);
  useEffect(() => {
    let active = true;
    profileRequest.current ??= get("me");
    profileRequest.current
      .then((profile) => {
        if (
          typeof profile?.username !== "string" ||
          !Array.isArray(profile.roles) ||
          typeof profile.csrf !== "string"
        )
          throw new Error();
        if (active) setUser(profile);
      })
      .catch((error) => {
        if (active) setUser(error.message === "401" ? null : "offline");
      });
    function restore(event: PageTransitionEvent) {
      if (event.persisted) window.location.reload();
    }
    window.addEventListener("pageshow", restore);
    return () => {
      active = false;
      window.removeEventListener("pageshow", restore);
    };
  }, []);
  return (
    <section className="mt-10 rounded-2xl bg-white p-7 shadow-sm border border-slate-200">
      {user === "loading" ? (
        "Checking session…"
      ) : user === "offline" ? (
        <p>
          Session unavailable.{" "}
          <a className="underline" href="/">
            Try again
          </a>
        </p>
      ) : user ? (
        <Identity.Provider value={user}>
          <Workspace />
        </Identity.Provider>
      ) : (
        <>
          <h1 className="text-3xl font-semibold tracking-tight">
            Sign in to InsightFlow
          </h1>
          <p className="my-5 text-slate-600">
            {window.location.search.includes("login=failed")
              ? "Sign-in failed. Please try again."
              : "Use your organization’s account to access your analytics."}
          </p>
          <Button asChild>
            <a href="/api/login/keycloak">Sign in with Keycloak</a>
          </Button>
        </>
      )}
    </section>
  );
}
