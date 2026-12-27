import js from "@eslint/js";
import ts from "typescript-eslint";
import hooks from "eslint-plugin-react-hooks";
// Application pages compose features. Reports consume only the public
// conversation reporting contract. Model and API code cannot import views.
function boundaries(files, blocked) {
  return {
    files,
    ignores: ["**/*.test.ts", "**/*.test.tsx"],
    rules: {
      "no-restricted-imports": [
        "error",
        {
          patterns: [
            {
              regex: blocked,
              message:
                "Use the owning feature's public contract or compose the features in src/app.",
            },
          ],
        },
      ],
    },
  };
}
const features = [
  "account",
  "exploration",
  "conversations",
  "glossary",
  "reports",
  "team",
];
export default [
  ...ts.configs.recommended,
  {
    files: ["**/*.{ts,tsx}"],
    plugins: { "react-hooks": hooks },
    rules: {
      ...js.configs.recommended.rules,
      "no-undef": "off",
      "no-unused-vars": "off",
      "@typescript-eslint/no-unused-vars": "error",
      "@typescript-eslint/consistent-type-imports": "error",
      "no-restricted-syntax": [
        "error",
        {
          selector: "ImportDeclaration[source.value=/^\\.\\.\\//]",
          message: "Use @/ for imports outside the current directory.",
        },
      ],
      "react-hooks/rules-of-hooks": "error",
      "react-hooks/exhaustive-deps": "error",
    },
  },
  boundaries(["src/{components,lib}/**/*.{ts,tsx}"], "^@/(app|features)/"),
  ...features.map((feature) => {
    const allowed =
      feature === "reports"
        ? "reports/|conversations/reporting$"
        : feature + "/";
    return boundaries(
      ["src/features/" + feature + "/**/*.{ts,tsx}"],
      "^@/(app/|features/(?!(?:" + allowed + ")))",
    );
  }),
  {
    files: [
      "src/features/**/{model,api,pdf}/**/*.ts",
      "src/features/**/*.types.ts",
    ],
    ignores: ["**/*.test.ts"],
    rules: {
      "no-restricted-syntax": [
        "error",
        {
          selector:
            "ImportDeclaration[source.value=/^(react$|.*(components|hooks|layout)\\/|\\.\\.\\/)/]",
          message:
            "Keep contracts, API calls and model code independent of React and presentation.",
        },
      ],
    },
  },
];
