/** Multi-selection in the tree: selected nodes, or else the active one. */
import type { WunderbaumNode } from "wb_node";
import { $ } from "../util/dom";
import { editor, tree } from "../state";

/** The keys of the selected nodes: the selected ones, or else the active one. */
export function selectedKeys(): string[] {
  const t = editor.tree;
  if (!t) return [];
  const selected = t.getSelectedNodes().map((n) => n.key);
  if (selected.length) return selected;
  const active = t.getActiveNode();
  return active ? [active.key] : [];
}

export function clearSelection(): void {
  for (const n of tree().getSelectedNodes()) n.setSelected(false);
}

/** Selects the visible nodes from one key to the other, as shift-click does. */
export function selectRange(fromKey: string, toKey: string): void {
  const visible: WunderbaumNode[] = [];
  tree().visit((n) => {
    visible.push(n);
    if (!n.expanded) return "skip";
  });
  const a = visible.findIndex((n) => n.key === fromKey);
  const b = visible.findIndex((n) => n.key === toKey);
  if (a < 0 || b < 0) return;
  clearSelection();
  for (let i = Math.min(a, b); i <= Math.max(a, b); i++) visible[i].setSelected(true);
}

export function updateSelectionInfo(): void {
  const n = selectedKeys().length;
  $("selection-info").textContent = n > 1 ? `${n} objects selected` : "";
}
