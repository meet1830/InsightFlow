import type { Turn } from "@/features/conversations/model/conversationTree";
import { useLayoutEffect, useRef, useState } from "react";

export function useConversationScroll(turns: Turn[]) {
  const timeline = useRef<HTMLDivElement>(null);
  const [away, setAway] = useState(false);
  const scrollOnOpen = useRef<boolean | number>(false);
  useLayoutEffect(() => {
    if (scrollOnOpen.current) {
      const target = scrollOnOpen.current;
      scrollOnOpen.current = false;
      // Only move the chat viewport. scrollIntoView can move the header as well.
      const pane = timeline.current;
      const last = pane?.querySelector(
        typeof target === "number"
          ? `[data-version="${target}"]`
          : "[data-version]:last-child",
      );
      if (pane && last) {
        pane.scrollTop +=
          last.getBoundingClientRect().top - pane.getBoundingClientRect().top;
      }
    }
    const el = timeline.current;
    if (!el) return;
    function update() {
      if (el) setAway(el.scrollHeight - el.scrollTop - el.clientHeight > 160);
    }
    update();
    if (typeof ResizeObserver === "undefined") return;
    const observer = new ResizeObserver(update);
    observer.observe(el);
    observer.observe(el.firstElementChild!);
    return () => observer.disconnect();
  }, [turns]);
  function latest() {
    const el = timeline.current;
    if (el) {
      el.scrollTop = el.scrollHeight;
      setAway(false);
    }
  }
  return { timeline, away, setAway, scrollOnOpen, latest };
}
