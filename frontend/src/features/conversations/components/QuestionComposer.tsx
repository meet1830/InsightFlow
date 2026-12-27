import composerStyles from "@/components/ui/Composer.module.css";
import { ArrowUp } from "lucide-react";

export function QuestionComposer({
  inputRef,
  initial,
  value,
  onChange,
  pending,
  onSubmit,
}: {
  inputRef?: React.Ref<HTMLTextAreaElement>;
  initial?: boolean;
  value: string;
  onChange: (value: string) => void;
  pending: boolean;
  onSubmit: () => void;
}) {
  return (
    <form
      className={composerStyles.composer}
      onSubmit={(event) => {
        event.preventDefault();
        if (!pending && value.trim()) onSubmit();
      }}
    >
      <textarea
        ref={inputRef}
        aria-label={initial ? "Ask a question" : "Reply to this answer"}
        placeholder={
          initial
            ? "Ask a question about your data…"
            : "Ask a follow-up question…"
        }
        rows={1}
        value={value}
        disabled={pending}
        onChange={(event) => onChange(event.target.value)}
        onKeyDown={(event) => {
          if (
            event.key === "Enter" &&
            !event.shiftKey &&
            !event.nativeEvent.isComposing
          ) {
            event.preventDefault();
            event.currentTarget.form?.requestSubmit();
          }
        }}
      />
      <button
        title={initial ? "Ask" : "Send reply"}
        disabled={pending || !value.trim()}
      >
        <ArrowUp size={19} />
        <span className="sr-only">{initial ? "Ask" : "Send reply"}</span>
      </button>
    </form>
  );
}
