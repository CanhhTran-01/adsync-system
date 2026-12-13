import { StrictMode } from "react";
import { createRoot } from "react-dom/client";
import "@fontsource/be-vietnam-pro/400.css";
import "@fontsource/be-vietnam-pro/600.css";
import "@fontsource/space-mono/latin-400.css";
import "@fontsource-variable/space-grotesk";
import { IdentityApp } from "./features/identity/IdentityApp";
import "./styles.css";

const root = document.getElementById("root");

if (!root) {
  throw new Error("Missing root element for the AdSync frontend");
}

createRoot(root).render(
  <StrictMode>
    <IdentityApp />
  </StrictMode>,
);
