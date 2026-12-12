/*
 * The editor's state shared between modules. Kept in one object so that each module reads the current values
 * (an imported `let` would do too, but could not be assigned from other modules).
 */
import type { Wunderbaum } from "wunderbaum";
import type { OpenInfo } from "./api/types";

export const editor = {
  /** The tree, once a document is open. */
  tree: null as Wunderbaum | null,
  /** The tree of the metamodels shown beside the models, while it is shown. */
  metamodelTree: null as Wunderbaum | null,
  /** The open document, from emfOpen or emfNew. */
  info: null as OpenInfo | null,
  /** The key of the object shown in the properties view. */
  propertiesKey: null as string | null,
  /** Where a shift-click range selection starts. */
  anchorKey: null as string | null,
  /** ?element=<URI fragment> to reveal once the tree is built. */
  pendingElement: null as string | null,
  /** Whether the document has unsaved changes. */
  dirty: false,
};

/** The tree; only called while a document is open. */
export function tree(): Wunderbaum {
  if (!editor.tree) throw new Error("No document is open");
  return editor.tree;
}

/** The open document; only called while one is open. */
export function info(): OpenInfo {
  if (!editor.info) throw new Error("No document is open");
  return editor.info;
}
