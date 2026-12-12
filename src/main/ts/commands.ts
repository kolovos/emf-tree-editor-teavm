/*
 * Running EMF commands from the UI: each goes to the Java side, and its result refreshes the tree, selects the
 * affected objects (as EMF's editors do) and updates undo/redo.
 */
import type { SlTooltip } from "@shoelace-style/shoelace";
import { api } from "./api/java";
import type { CommandResult, EditorState } from "./api/types";
import { updateElementParam } from "./links";
import { chooseFeature } from "./menu/feature-chooser";
import { showProperties } from "./properties/view";
import { editor, tree } from "./state";
import { isResource } from "./tree/nodes";
import { rebuildTree, refreshTree, reveal } from "./tree/refresh";
import { clearSelection, selectedKeys, updateSelectionInfo } from "./tree/selection";
import { $, MOD, REDO_SHORTCUT } from "./util/dom";
import { error, setStatus } from "./util/notify";
import { updateHeader } from "./views";
import type { WunderbaumNode } from "wb_node";

/** Handles the result of a command: refresh, then select the affected objects, as EMF does. */
export async function afterCommand(result: CommandResult, done?: string): Promise<void> {
  if (!result.ok) {
    error(result.error);
    return;
  }
  try {
    await refreshTree();
  } catch (e) {
    // Never leave the tree out of step with the model: rebuild it from the resource down
    console.error("Tree refresh failed; rebuilding the tree", e);
    await rebuildTree();
  }
  if (result.select?.length) {
    const nodes: WunderbaumNode[] = [];
    for (const path of result.select) {
      const node = await reveal(path);
      if (node) nodes.push(node);
    }
    if (nodes.length) {
      clearSelection();
      for (const n of nodes) n.setSelected(true);
      const last = nodes[nodes.length - 1];
      await last.setActive(true, { noEvents: true });
      last.scrollIntoView();
      editor.anchorKey = last.key;
    }
  }
  const active = tree().getActiveNode();
  showProperties(active ? active.key : editor.propertiesKey);
  // Positional fragments (e.g. //@books.1) change when objects move
  if (active) updateElementParam(active.key);
  updateState(result.state);
  updateSelectionInfo();
  updateHeader();
  if (done) setStatus(done);
}

/** Shows the command stack's state: undo/redo and whether there are unsaved changes. */
export function updateState(state: EditorState = api.state()): void {
  $<HTMLButtonElement>("undo-button").disabled = !state.canUndo;
  $<HTMLButtonElement>("redo-button").disabled = !state.canRedo;
  $<SlTooltip>("undo-tip").content = state.canUndo ? `Undo ${state.undoLabel} (${MOD}Z)` : "Undo";
  $<SlTooltip>("redo-tip").content = state.canRedo ? `Redo ${state.redoLabel} (${REDO_SHORTCUT})` : "Redo";
  $("dirty").hidden = !state.dirty;
  editor.dirty = state.dirty;
}

export function undo(): void {
  afterCommand(api.undo(), "Undone");
}

export function redo(): void {
  afterCommand(api.redo(), "Redone");
}

export function cut(keys = selectedKeys()): void {
  afterCommand(api.cut(keys), "Cut to the clipboard");
}

export function copy(keys = selectedKeys()): void {
  const result = api.copy(keys);
  if (!result.ok) {
    error(result.error);
    return;
  }
  updateState(result.state);
  setStatus(`Copied ${keys.length} object(s)`);
}

/** Pastes into the object, asking which feature to paste into when there are several. */
export async function paste(keys = selectedKeys(), feature: string | null = null): Promise<void> {
  if (keys.length !== 1) {
    error("Select one object to paste into.");
    return;
  }
  if (!feature) {
    const features = api.menu(keys).pasteFeatures ?? [];
    if (features.length > 1) {
      const row = tree().findKey(keys[0])?.getColElem(0) ?? document.querySelector("#tree .wb-row.wb-active .wb-title");
      const r = row ? row.getBoundingClientRect() : { left: 100, bottom: 100 };
      feature = await chooseFeature(r.left + 24, r.bottom, "Paste into", features);
      if (!feature) return;
    }
  }
  afterCommand(api.paste(keys[0], feature), "Pasted");
}

export function remove(keys = selectedKeys()): void {
  if (!keys.length) return;
  const resources = keys.every((k) => { const n = tree().findKey(k); return !!n && isResource(n); });
  afterCommand(api.delete(keys), resources ? "Removed from the editor" : "Deleted");
}

export function createChild(index: number, sibling: boolean): void {
  afterCommand(api.createChild(index, sibling), sibling ? "Created a sibling" : "Created a child");
}
