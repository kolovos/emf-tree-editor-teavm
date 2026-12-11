/** The page's views: loading, the welcome (open) page, and the editor. */
import type { SlBadge, SlButton } from "@shoelace-style/shoelace";
import { updateState } from "./commands";
import { editor, info } from "./state";
import { updateTypeToggle } from "./toolbar";
import { createTree } from "./tree/tree";
import { $ } from "./util/dom";
import { setStatus } from "./util/notify";

export const TITLE = "EMF Tree Editor";

export function showWelcome(): void {
  $("welcome-cancel").hidden = !editor.info;
  $("loading").hidden = true;
  $("editor").hidden = true;
  $("welcome").hidden = false;
}

/** Shows the editor for the document just opened (editor.info). */
export function showEditor(): void {
  const doc = info();
  showEditorView();
  $("file-name").textContent = doc.fileName;
  const mode = $<SlBadge>("mode");
  if (doc.mode === "model") {
    mode.textContent = "Model · " + doc.metamodelName;
    mode.variant = "primary";
    document.title = `${doc.fileName} – ${TITLE}`;
  } else {
    mode.textContent = "Metamodel";
    mode.variant = "success";
    document.title = `${doc.fileName} (metamodel) – ${TITLE}`;
  }
  editor.propertiesKey = null;
  editor.anchorKey = null;
  updateTypeToggle();
  createTree();
  updateState(doc.state);
  setStatus(doc.mode === "model"
    ? "Editing a model. The metamodel cannot be changed."
    : "Editing the metamodel. Save downloads it as Ecore and as Emfatic.");
}

/** Switches to the editor view, e.g. back from the open page. */
export function showEditorView(): void {
  $("loading").hidden = true;
  $("welcome").hidden = true;
  $("editor").hidden = false;
  $("document").hidden = false;
  $<SlButton>("save-button").disabled = false;
}
