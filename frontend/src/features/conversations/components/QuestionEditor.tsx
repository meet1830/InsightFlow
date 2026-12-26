import { Button } from "@/components/ui/button";

export function QuestionEditor({
  value,
  pending,
  onChange,
  onSave,
  onCancel,
}: {
  value: string;
  pending: boolean;
  onChange: (value: string) => void;
  onSave: () => void;
  onCancel: () => void;
}) {
  return (
    <form
      className="space-y-4"
      onSubmit={(event) => {
        event.preventDefault();
        onSave();
      }}
    >
      <label htmlFor="question" className="block text-xl font-semibold">
        Edit question
      </label>
      <textarea
        id="question"
        className="w-full rounded-lg border border-slate-300 p-3 focus:outline-primary"
        rows={4}
        placeholder="Show the latest five orders"
        value={value}
        disabled={pending}
        onChange={(event) => onChange(event.target.value)}
      />
      <p className="text-sm text-slate-600">
        Use synthetic data only. Every submitted question is saved in your
        private history.
      </p>
      <div className="flex gap-2">
        <Button disabled={pending || !value.trim()}>Save and run</Button>
        <Button type="button" disabled={pending} onClick={onCancel}>
          Cancel
        </Button>
      </div>
    </form>
  );
}
