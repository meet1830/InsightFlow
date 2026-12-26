import { ConversationWorkspace } from "@/app/ConversationWorkspace";
import { AppShell } from "@/app/layout/AppShell";
import { WelcomeScreen } from "@/app/layout/WelcomeScreen";
import { Button } from "@/components/ui/button";
import { SignInPanel } from "@/features/account/components/SignInPanel";
import { useSession } from "@/features/account/hooks/useSession";

export function AccountPage({ health }: { health?: React.ReactNode }) {
  const { session, error, expire, retry } = useSession();
  return (
    <>
      {session?.analyst && (
        <div hidden={!!error} inert={!!error}>
          <ConversationWorkspace
            key={session.id}
            session={session}
            csrfToken={session.csrfToken}
            onExpired={expire}
            health={health}
          />
        </div>
      )}
      {(!session?.analyst || error) && (
        <AppShell
          key={error ? "unverified" : (session?.id ?? "guest")}
          session={error ? undefined : session}
          health={health}
          onExpired={expire}
          accountAction={
            session === null && !error ? (
              <Button asChild>
                <a href="/oauth2/authorization/keycloak">
                  Sign in or create account
                </a>
              </Button>
            ) : error ? (
              <Button onClick={retry}>Check session</Button>
            ) : (
              <span>Checking session…</span>
            )
          }
        >
          <WelcomeScreen>
            <SignInPanel error={error} signedOut={session === null} />
          </WelcomeScreen>{" "}
        </AppShell>
      )}
    </>
  );
}
