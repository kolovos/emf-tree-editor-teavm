/*
 * Keeps the tree in step with the model after commands, without rebuilding it: nodes whose children changed get
 * new children, and expansion and selection are kept.
 */
import type { WunderbaumNode } from "wb_node";
import { api } from "../api/java";
import { tree } from "../state";
import { toTreeNode, updateTreeNode } from "./nodes";

interface ViewState {
  expanded: Set<string>;
  selected: Set<string>;
  active?: string;
}

/** Nodes that were open when they lost their last child, to reopen if they get children again. */
const emptiedWhileExpanded = new Set<string>();

/** The node of the resource at the top of the tree. */
function resourceNode(): WunderbaumNode {
  return tree().root.children![0];
}

/** Brings the tree in line with the model after a command, keeping expanded nodes expanded. */
export async function refreshTree(): Promise<void> {
  const t = tree();
  // Expansion and selection are recorded for the whole tree first, as a command can move
  // objects between parents (drag and drop, cut and paste) and they should stay expanded.
  const view: ViewState = {
    expanded: new Set(),
    selected: new Set(t.getSelectedNodes().map((n) => n.key)),
    active: t.getActiveNode()?.key,
  };
  t.visit((n) => { if (n.expanded) view.expanded.add(n.key); });
  // The resource node at the top is never replaced
  await syncChildren(resourceNode(), view);
}

/** Rebuilds the tree below the resource; the fallback if a refresh fails. */
export async function rebuildTree(): Promise<void> {
  const root = resourceNode();
  root.removeChildren();
  root.addChildren(api.children(root.key).map(toTreeNode));
  await root.setExpanded(true);
}

/**
 * Removes the nodes with the keys from wherever they are in the tree. Wunderbaum keys are
 * unique, so an object that a command moved must leave its old parent before it is added
 * under its new one, which the refresh may visit first.
 */
export function detach(keys: string[]): void {
  for (const key of keys) tree().findKey(key)?.remove();
}

async function syncChildren(node: WunderbaumNode, view: ViewState): Promise<void> {
  // Only called for loaded nodes; an expanded leaf (e.g. an empty package) has no children array yet
  const kids = api.children(node.key);
  const oldKeys = (node.children || []).map((c) => c.key);
  const newKeys = kids.map((k) => k.key);
  const same = oldKeys.length === newKeys.length && oldKeys.every((k, i) => k === newKeys[i]);
  if (!same) {
    if (!node.children) node.children = [];
    const wasExpanded = node.expanded;
    node.removeChildren();
    if (kids.length) {
      detach(newKeys);
      node.addChildren(kids.map(toTreeNode));
      // removeChildren() collapses the node
      if (wasExpanded) await node.setExpanded(true);
      await restoreExpansion(node, view.expanded);
      node.visit((n) => {
        if (view.selected.has(n.key)) n.setSelected(true);
        if (n.key === view.active) n.setActive(true, { noEvents: true });
      });
    } else {
      if (wasExpanded) emptiedWhileExpanded.add(node.key);
      node.expanded = false;
      node.lazy = false;
      node.children = null;
    }
    node.update();
    return;
  }
  if (!node.children) return;
  for (let i = 0; i < kids.length; i++) {
    const child = node.children[i];
    const data = kids[i];
    updateTreeNode(child, data);
    if (!child.expanded && data.lazy && emptiedWhileExpanded.delete(child.key)) {
      // It was open when it became empty (e.g. its only child was moved away) and has children again (e.g. undo)
      child.resetLazy();
      await child.setExpanded(true);
    } else if (child.expanded) {
      await syncChildren(child, view);
    } else if (child.children || !!child.lazy !== !!data.lazy) {
      // Collapsed: reload its children when it is next expanded
      if (data.lazy) {
        child.resetLazy();
      } else {
        child.children = null;
        child.lazy = false;
        child.update();
      }
    }
  }
}

async function restoreExpansion(node: WunderbaumNode, expanded: Set<string>): Promise<void> {
  for (const child of node.children || []) {
    if (expanded.has(child.key) && child.lazy !== false) {
      await child.setExpanded(true);
      await restoreExpansion(child, expanded);
    }
  }
}

/** Expands the ancestors on a path of keys, and returns the node at its end. */
export async function reveal(path: string[]): Promise<WunderbaumNode | null> {
  let node: WunderbaumNode | null = null;
  for (let i = 0; i < path.length; i++) {
    node = tree().findKey(path[i]);
    if (!node) return null;
    if (i < path.length - 1 && !node.expanded) await node.setExpanded(true);
  }
  return node;
}
