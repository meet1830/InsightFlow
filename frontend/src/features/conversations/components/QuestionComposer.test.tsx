import { cleanup, fireEvent, render, screen } from "@testing-library/react";
import { afterEach, expect, it, vi } from "vitest";
import { QuestionComposer } from "./QuestionComposer";

afterEach(cleanup);
it("ignores Enter during composition and blocks empty or pending submissions", () => {
  const onSubmit = vi.fn();
  const props = {
    initial: true,
    onSubmit,
    onChange: vi.fn(),
    pending: false,
    value: "Orders",
  };
  const { rerender } = render(<QuestionComposer {...props} />);
  const field = screen.getByRole("textbox");
  fireEvent.keyDown(field, { key: "Enter", isComposing: true });
  rerender(<QuestionComposer {...props} value="   " />);
  fireEvent.submit(field.closest("form")!);
  rerender(<QuestionComposer {...props} pending />);
  fireEvent.submit(field.closest("form")!);
  expect(onSubmit).not.toHaveBeenCalled();
});
