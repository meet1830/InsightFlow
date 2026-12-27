// These are editable questions and public synthetic examples. Answers always
// come from the normal analysis workflow.
export const starters = [
  {
    title: "Top products",
    question:
      "Which five products sold the most units in completed orders in 2026? Show names and units.",
    follow:
      "Show the same ranking for Maharashtra. List five product names and units sold on completed orders shipped there in 2026.",
  },
  {
    title: "Monthly trend",
    question:
      "Count completed orders by month from June 1 to November 30, 2026 in India. Show each month and its count.",
    follow:
      "Show monthly counts of completed orders from June 1 to November 30, 2025 in India.",
  },
  {
    title: "Investigate a decline",
    question:
      "Investigate the sales decline in Maharashtra for completed orders only. Compare November 2026 with November 2025 by order date in India. Show monthly order counts and captured payment totals.",
    follow: "What about Karnataka?",
  },
  {
    title: "Customer loyalty",
    question:
      "How much did repeat customers pay in total? Sum captured payments for customers with at least two completed orders, counting only completed orders.",
    follow:
      "How many distinct customers had at least two completed orders across all dates? Return a single total for the whole group.",
  },
];

export const tables = [
  {
    name: "orders",
    label: "Orders",
    note: "One checkout per order. Dates refer to placement unless you ask for delivery.",
    example: "Order 6993 · 30 November 2026",
    question:
      "Show the latest five orders by creation time, breaking ties by ID descending.",
  },
  {
    name: "order_items",
    label: "Order items",
    note: "Each line records a product, units, price at purchase and the total line discount.",
    example: "2 × ₹500 less ₹100 = ₹900",
    question:
      "Which products received the largest total discounts on completed orders?",
  },
  {
    name: "payments",
    label: "Payments",
    note: "At most one attempt per order. Only captured payments count as collected. Capture time is unavailable.",
    example: "Order 12 · ₹4,718.20 captured",
    question: "Compare payment failure rates by payment method.",
  },
  {
    name: "returns",
    label: "Returns",
    note: "Each returned item has a row. Dates show when the return was requested. Settlement dates are unavailable.",
    example: "Return 51090 · ₹199 settled",
    question:
      "Show the five latest return rows by request date and ID descending.",
  },
  {
    name: "customers",
    label: "Customers",
    note: "A shopper’s home region can differ from the shipping region.",
    example: "Meera Bose · Nagpur",
    question: "How many registered customers have never placed an order?",
  },
  {
    name: "products",
    label: "Products",
    note: "Current catalog prices can differ from historical prices.",
    example: "Fitness band · ₹1,799",
    question: "Which products have never been ordered?",
  },
  {
    name: "categories",
    label: "Categories",
    note: "Each product belongs to one category.",
    example: "Electronics · Footwear · Books",
    question: "Show completed units sold per category.",
  },
  {
    name: "regions",
    label: "Regions",
    note: "Use the order’s region for shipping and the customer’s region for residence.",
    example: "Maharashtra · Karnataka",
    question: "Compare completed order counts by shipping state.",
  },
];

export type Table = {
  name: { schema: string; table: string };
  columns: {
    name: string;
    type: string;
    description?: string;
    allowedValues?: string[];
  }[];
  keys: { primary: boolean; columns: string[] }[];
  foreignKeys: {
    target: { schema: string; table: string };
    columns: { source: string; target: string }[];
  }[];
};
