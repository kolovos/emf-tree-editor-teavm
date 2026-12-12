/** The page's views: loading, the welcome (open) page, and the editor. */
import type { SlBadge, SlButton } from "@shoelace-style/shoelace";
import { updateState } from "./commands";
import { editor, info } from "./state";
import { updateTypeToggle } from "./toolbar";
import { createTree } from "./tree/tree";
import { $ } from "./util/dom";
import { setStatus } from "./util/notify";
import { closeXmi } from "./xmi-view";
import { resetMetamodels } from "./metamodels";

export const TITLE = "EMF Tree Editor";

export function showWelcome(): void {
  $("welcome-cancel").hidden = !editor.info;
  $("loading").hidden = true;
  $("editor").hidden = true;
  $("welcome").hidden = false;
}

/** Shows the editor for the resources just opened (editor.info). */
export function showEditor(): void {
  const doc = info();
  showEditorView();
  editor.propertiesKey = null;
  editor.anchorKey = null;
  // Keys belong to the session, so a view of the previous files cannot be followed
  closeXmi();
  resetMetamodels();
  updateTypeToggle();
  createTree();
  updateHeader();
  updateState(doc.state);
  const several = doc.roots.length > 1;
  setStatus(doc.mode === "model"
    ? `Editing ${several ? "models" : "a model"}. ${doc.metamodels.length > 1 ? "The metamodels" : "The metamodel"} cannot be changed.`
    : `Editing ${several ? "metamodels" : "the metamodel"}. Save downloads ${several ? "each" : "it"} as Ecore and as Emfatic.`);
}

/** Shows what is open in the toolbar and the page's title: the first resource, and how many others there are. */
export function updateHeader(): void {
  const doc = info();
  const names = (editor.tree?.root.children ?? []).map((n) => n.title);
  const first = names[0] ?? "";
  const label = names.length > 1 ? `${first} +${names.length - 1}` : first;
  const fileName = $("file-name");
  fileName.textContent = label;
  fileName.title = names.join("\n");
  const mode = $<SlBadge>("mode");
  mode.title = doc.metamodels.join("\n");
  if (doc.mode === "model") {
    const metamodels = doc.metamodels.length > 1 ? `${doc.metamodels.length} metamodels` : doc.metamodels[0] ?? "";
    mode.textContent = (names.length > 1 ? "Models · " : "Model · ") + metamodels;
    mode.variant = "primary";
    document.title = `${label} – ${TITLE}`;
  } else {
    mode.textContent = names.length > 1 ? "Metamodels" : "Metamodel";
    mode.variant = "success";
    document.title = `${label} (metamodel) – ${TITLE}`;
  }
}

/** Switches to the editor view, e.g. back from the open page. */
export function showEditorView(): void {
  $("loading").hidden = true;
  $("welcome").hidden = true;
  $("editor").hidden = false;
  $("document").hidden = false;
  $<SlButton>("save-button").disabled = false;
}
