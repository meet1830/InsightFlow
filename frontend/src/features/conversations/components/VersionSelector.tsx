import { ChevronLeft, ChevronRight } from "lucide-react";

export function VersionSelector({
  siblings,
  version,
  disabled,
  onSelect,
}: {
  siblings: number[];
  version: number;
  disabled: boolean;
  onSelect: (version: number) => void;
}) {
  if (siblings.length < 2) return null;
  const position = siblings.indexOf(version);
  return (
    <>
      <button
        aria-label="Previous version"
        className="cursor-pointer p-1 disabled:opacity-30"
        disabled={disabled || position === 0}
        onClick={() => onSelect(siblings[position - 1])}
      >
        <ChevronLeft size={18} />
      </button>
      <span>
        {position + 1} / {siblings.length}
      </span>
      <button
        aria-label="Next version"
        className="cursor-pointer p-1 disabled:opacity-30"
        disabled={disabled || position === siblings.length - 1}
        onClick={() => onSelect(siblings[position + 1])}
      >
        <ChevronRight size={18} />
      </button>
    </>
  );
}
