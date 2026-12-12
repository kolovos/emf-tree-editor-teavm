import type { SlAlert, SlDialog } from "@shoelace-style/shoelace";
import { $, escapeHtml } from "./dom";

export function toast(message: string, variant: SlAlert["variant"] = "primary", icon = "info-circle", duration = 4000): void {
  const alert = Object.assign(document.createElement("sl-alert") as SlAlert, {
    variant, closable: true, duration,
    innerHTML: `<sl-icon slot="icon" name="${icon}"></sl-icon>${escapeHtml(message)}`,
  });
  document.body.append(alert);
  customElements.whenDefined("sl-alert").then(() => alert.toast());
}

export function error(message: string | undefined): void {
  toast(message || "The action failed.", "danger", "exclamation-octagon", 6000);
}

export function warn(message: string, duration = 8000): void {
  toast(message, "warning", "exclamation-triangle", duration);
}

/** Shows a line in the status bar. */
export function setStatus(text: string): void {
  $("status").textContent = text;
}

/** Shows a dialog with a message and a list of problems. */
export function showProblems(message: string, problems: string[], label = "The files could not be opened"): void {
  $<SlDialog>("problems-dialog").label = label;
  $("problems-message").textContent = message;
  $("problems-list").innerHTML = problems.map((p) => `<li>${escapeHtml(p)}</li>`).join("");
  $<SlDialog>("problems-dialog").show();
}
