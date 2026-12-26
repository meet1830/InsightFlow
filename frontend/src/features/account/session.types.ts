export type Session = {
  displayName?: string;
  id: string;
  email: string;
  administrator: boolean;
  analyst: boolean;
  csrfToken: string;
};
