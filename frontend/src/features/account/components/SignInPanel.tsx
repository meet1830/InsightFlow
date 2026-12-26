import composerStyles from "@/components/ui/Composer.module.css";

export function SignInPanel({
  error,
  signedOut,
}: {
  error: string;
  signedOut: boolean;
}) {
  const failed = new URLSearchParams(location.search).get("login") === "failed";
  return (
    <>
      {" "}
      <textarea
        disabled
        rows={1}
        className={composerStyles.composer}
        aria-label="Ask a question"
        placeholder="Sign in or register to start chatting"
      />
      {error && <p role="alert">{error}</p>}
      {signedOut && !error && (
        <>
          {failed && (
            <p role="alert">
              Sign-in failed. Check your team access or try again.
            </p>
          )}
          <p className="hint">
            Register with a sample email and a unique password. Unverified
            emails are visible to team administrators.
          </p>
        </>
      )}
    </>
  );
}
