import { StrictMode } from "react";
import { createRoot } from "react-dom/client";
import "./styles.css";

const root = document.getElementById("root");

if (!root) {
  throw new Error("Missing root element for the AdSync frontend");
}

createRoot(root).render(
  <StrictMode>
    <main>
      <h1>AdSync</h1>
    </main>
  </StrictMode>,
);
