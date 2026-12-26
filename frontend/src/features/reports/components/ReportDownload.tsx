import { ReportDialog } from "@/features/reports/components/ReportDialog";
import { eligible, type ReportProps } from "@/features/reports/report.types";
import { Download } from "lucide-react";
import { useState } from "react";

export function ReportDownload(props: ReportProps) {
  const [open, setOpen] = useState(false);
  if (!props.items.some(eligible)) return null;
  return (
    <>
      <button
        className="icon-action"
        title="Download PDF"
        type="button"
        onClick={() => setOpen(true)}
      >
        <Download size={16} />
        <span className="sr-only">Download PDF</span>
      </button>
      {open && <ReportDialog {...props} close={() => setOpen(false)} />}
    </>
  );
}
