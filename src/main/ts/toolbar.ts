/** The toolbar and the tree's header buttons, the theme, and the other page-wide controls. */
import type { SlDialog, SlIconButton, SlTooltip } from "@shoelace-style/shoelace";
import { redo, undo } from "./commands";
import { showOpenPage } from "./open/welcome";
import { darkTheme, setDarkTheme, setShowFeatures, setShowTypes, showFeatures, showTypes } from "./prefs";
import { refreshProperties } from "./properties/view";
import { save } from "./save";
import { editor } from "./state";
import { rerenderFeatures, retitle } from "./tree/nodes";
import { $ } from "./util/dom";

export function setupToolbar(): void {
  $("undo-button").addEventListener("click", undo);
  $("redo-button").addEventListener("click", redo);
  $("save-button").addEventListener("click", save);
  $("open-button").addEventListener("click", showOpenPage);
  $("expand-all").addEventListener("click", () => editor.tree?.expandAll(true, { depth: 6, loadLazy: true }));
  $("collapse-all").addEventListener("click", () => editor.tree?.expandAll(false));
  $("toggle-features").addEventListener("click", () => {
    setShowFeatures(!showFeatures());
    updateFeatureToggle();
    rerenderFeatures();
  });
  updateFeatureToggle();
  $("toggle-types").addEventListener("click", () => {
    setShowTypes(!showTypes());
    updateTypeToggle();
    retitle();
  });
  $("property-filter").addEventListener("sl-input", refreshProperties);
  $("problems-close").addEventListener("click", () => $<SlDialog>("problems-dialog").hide());
  $("save-cancel").addEventListener("click", () => $<SlDialog>("save-dialog").hide());
  setupTheme();
  // Warn before leaving the page with unsaved changes
  window.addEventListener("beforeunload", (e) => {
    if (editor.dirty) {
      e.preventDefault();
      e.returnValue = "";
    }
  });
}

/** Shows whether the tree shows element types, which is per mode, so is updated when a document is opened. */
export function updateTypeToggle(): void {
  const on = showTypes();
  $("toggle-types").classList.toggle("on", on);
  $<SlTooltip>("toggle-types-tip").content = on ? "Hide element types" : "Show element types";
}

function updateFeatureToggle(): void {
  const on = showFeatures();
  const button = $<SlIconButton>("toggle-features");
  button.name = on ? "tags" : "tag";
  button.classList.toggle("on", on);
  $<SlTooltip>("toggle-features-tip").content = on ? "Hide containing features" : "Show containing features";
}

function setupTheme(): void {
  applyTheme(darkTheme());
  $("theme-button").addEventListener("click", () => {
    const dark = !document.documentElement.classList.contains("sl-theme-dark");
    setDarkTheme(dark);
    applyTheme(dark);
  });
}

function applyTheme(dark: boolean): void {
  document.documentElement.classList.toggle("sl-theme-dark", dark);
  document.documentElement.classList.toggle("sl-theme-light", !dark);
  $<SlIconButton>("theme-button").name = dark ? "sun" : "moon";
}
