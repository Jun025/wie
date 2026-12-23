import { StrictMode } from "react";
import { createRoot } from "react-dom/client";
import App from "./App.tsx";
import "./index.css";
import { applyTheme } from "./hooks/useTheme";

// Apply the saved theme before React renders (the useTheme hook keeps it in sync
// afterwards). Done in bundled JS — not an inline <script> — to satisfy the CSP
// (`script-src 'self'`). Device-local preference only; never sent to the server.
let saved: string | null = null;
try {
  saved = localStorage.getItem("wie-theme");
} catch {
  /* private mode */
}
applyTheme(saved === "light" ? "light" : "dark");

createRoot(document.getElementById("root")!).render(
  <StrictMode>
    <App />
  </StrictMode>,
);
