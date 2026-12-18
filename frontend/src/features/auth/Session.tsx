import { useEffect, useState, useRef } from "react";
import { get, isRecord, ApiError } from "@/lib/api";
import { Administration } from "@/features/administration/Administration";
import { Workspace } from "@/features/workspace/Workspace";
import { Button } from "@/components/ui/button";

type Profile = { username: string; roles: string[]; csrf: string };

async function loadProfile(): Promise<Profile> {
  const profile = await get("me");
  if (
    !isRecord(profile) ||
    typeof profile.username !== "string" ||
    !Array.isArray(profile.roles) ||
    !profile.roles.every((role) => typeof role === "string") ||
    typeof profile.csrf !== "string"
  ) {
    throw new Error("Invalid profile");
  }
  return {
    username: profile.username,
    roles: profile.roles,
    csrf: profile.csrf,
  };
}

function SignedIn({ user }: { user: Profile }) {
  const admin = user.roles.includes("ADMIN");
  const analyst = user.roles.includes("ANALYST");
  const path = window.location.pathname;
  const selected = path.match(/^\/workspace\/(\d+)$/)?.[1];
  const administration =
    path === "/admin" || (path === "/" && admin && !analyst);
  const permitted = administration ? admin : analyst;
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

      {!permitted && <p>Access denied. Contact your administrator.</p>}
      {permitted && administration && <Administration />}
      {permitted && !administration && (
        <Workspace csrf={user.csrf} selected={selected} />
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
    profileRequest.current ??= loadProfile();
    profileRequest.current
      .then((profile) => {
        if (active) setUser(profile);
      })
      .catch((error) => {
        if (active)
          setUser(
            error instanceof ApiError && error.status === 401
              ? null
              : "offline",
          );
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
    <section className="mt-6 rounded-2xl bg-white p-4 sm:p-7 shadow-sm border border-slate-200">
      {user === "loading" && "Checking session…"}
      {user === "offline" && (
        <p>
          Session unavailable.{" "}
          <a className="underline" href="/">
            Try again
          </a>
        </p>
      )}
      {user === null && <SignIn />}
      {typeof user === "object" && user !== null && <SignedIn user={user} />}
    </section>
  );
}

function SignIn() {
  return (
    <>
      <h1 className="text-3xl font-semibold tracking-tight">
        Sign in to InsightFlow
      </h1>
      <p className="my-5 text-slate-600">
        {new URLSearchParams(window.location.search).get("login") === "failed"
          ? "Sign-in failed. Please try again."
          : "Use your organization’s account to access your analytics."}
      </p>
      <Button asChild>
        <a href="/api/login/keycloak">Sign in with Keycloak</a>
      </Button>
    </>
  );
}
