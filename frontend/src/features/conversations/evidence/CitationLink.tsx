import type { Citation } from "@/features/conversations/model/answer.types";

export function CitationLink({
  cell,
  version,
}: {
  cell: Citation;
  version: number;
}) {
  return (
    <a
      className="font-medium text-blue-800 underline underline-offset-2"
      href={`#cell-${version}-${cell.check}-${cell.row}-${cell.column}`}
    >
      {cell.value} {cell.period && `(${cell.period}) `}· Check {cell.check}, row{" "}
      {cell.row}
    </a>
  );
}
