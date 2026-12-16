import { useCallback } from "react";
import { get, isRecord } from "@/lib/api";
import { usePage } from "@/lib/usePage";

type Conversation = { id: string; title: string };

function isConversation(value: unknown): value is Conversation {
  return (
    isRecord(value) &&
    typeof value.id === "string" &&
    typeof value.title === "string"
  );
}

async function loadConversations(id?: string): Promise<Conversation[]> {
  if (id) {
    const conversation = await get("conversations/" + id);
    if (!isConversation(conversation)) throw new Error("Invalid conversation");
    return [conversation];
  }
  const list = await get("conversations");
  if (!Array.isArray(list) || !list.every(isConversation)) {
    throw new Error("Invalid conversation list");
  }
  return list;
}

export function Workspace({ selected }: { selected?: string }) {
  const load = useCallback(() => loadConversations(selected), [selected]);
  const page = usePage(load);
  if (page.status === "loading") return "Loading…";
  if (page.status === "error") {
    if (selected && page.code === 404) return "Conversation not found.";
    return "Unable to open this page.";
  }
  return (
    <>
      <h1 className="mb-4 text-2xl font-semibold">
        {selected ? "Conversation" : "Analytics workspace"}
      </h1>
      {page.data.length === 0 && "No conversations yet."}
      {page.data.map((item) => (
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
  );
}
