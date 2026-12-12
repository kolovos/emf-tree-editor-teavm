/*
 * Keeps the tree in step with the model after commands, without rebuilding it: nodes whose children changed get
 * new children, and expansion and selection are kept.
 */
import type { WbNodeData } from "types";
import type { Wunderbaum } from "wunderbaum";
import type { WunderbaumNode } from "wb_node";
import { api } from "../api/java";
import type { NodeJson } from "../api/types";
import { info, tree } from "../state";
import { toTreeNode, updateTreeNode } from "./nodes";

/** A tree to keep in step: its top-level nodes, and how objects become nodes. */
export interface SyncedTree {
  tree: Wunderbaum;
  top: () => NodeJson[];
  toNode: (data: NodeJson) => WbNodeData;
  /** Whether nodes show their types, for updating their titles. */
  types?: boolean;
  /** The children of an object, if not as the Java side gives them (e.g. sorted). */
  children?: (key: string) => NodeJson[];
}

/** The tree of the resources being edited. */
const editedTree = (): SyncedTree => ({
  tree: tree(), top: () => api.children(info().rootKey), toNode: (n) => toTreeNode(n),
});

interface ViewState {
  expanded: Set<string>;
  selected: Set<string>;
  active?: string;
}

/** Nodes that were open when they lost their last child, to reopen if they get children again. */
const emptiedWhileExpanded = new Set<string>();

/**
 * Brings a tree (by default the resources being edited) in line with the model after a command, keeping expanded
 * nodes expanded.
 */
export async function refreshTree(synced: SyncedTree = editedTree()): Promise<void> {
  const t = synced.tree;
  // Expansion and selection are recorded for the whole tree first, as a command can move
  // objects between parents (drag and drop, cut and paste) and they should stay expanded.
  const view: ViewState = {
    expanded: new Set(),
    selected: new Set(t.getSelectedNodes().map((n) => n.key)),
    active: t.getActiveNode()?.key,
  };
  t.visit((n) => { if (n.expanded) view.expanded.add(n.key); });
  await syncChildren(synced, t.root, view);
}

/** Rebuilds the tree from the resources down; the fallback if a refresh fails. */
export async function rebuildTree(): Promise<void> {
  const root = tree().root;
  root.removeChildren();
  for (const resource of api.children(info().rootKey)) {
    root.addChildren({ ...toTreeNode(resource), lazy: false, expanded: true, children: api.children(resource.key).map((n) => toTreeNode(n)) });
  }
}

/**
 * Removes the nodes with the keys from wherever they are in the tree. Wunderbaum keys are
 * unique, so an object that a command moved must leave its old parent before it is added
 * under its new one, which the refresh may visit first.
 */
export function detach(keys: string[], t: Wunderbaum = tree()): void {
  for (const key of keys) t.findKey(key)?.remove();
}

async function syncChildren(synced: SyncedTree, node: WunderbaumNode, view: ViewState): Promise<void> {
  const t = synced.tree;
  // Only called for loaded nodes; an expanded leaf (e.g. an empty package) has no children array yet
  const top = node === t.root;
  const kids = top ? synced.top() : (synced.children ?? api.children)(node.key);
  const oldKeys = (node.children || []).map((c) => c.key);
  const newKeys = kids.map((k) => k.key);
  const same = oldKeys.length === newKeys.length && oldKeys.every((k, i) => k === newKeys[i]);
  if (!same) {
    if (!node.children) node.children = [];
    const wasExpanded = node.expanded;
    // A resource that was not there before (new, or added back by undo) is shown expanded
    const fresh = top ? new Set(newKeys.filter((k) => !oldKeys.includes(k))) : new Set<string>();
    node.removeChildren();
    if (kids.length) {
      detach(newKeys, t);
      node.addChildren(kids.map(synced.toNode));
      for (const k of fresh) view.expanded.add(k);
      // removeChildren() collapses the node
      if (wasExpanded && !top) await node.setExpanded(true);
      await restoreExpansion(node, view.expanded);
      // and with its first object open, as when it was opened
      for (const k of fresh) await t.findKey(k)?.children?.[0]?.setExpanded(true).catch(() => {});
      node.visit((n) => {
        if (view.selected.has(n.key)) n.setSelected(true);
        if (n.key === view.active) n.setActive(true, { noEvents: true });
      });
    } else if (!top) {
      if (wasExpanded) emptiedWhileExpanded.add(node.key);
      node.expanded = false;
      node.lazy = false;
      node.children = null;
    }
    if (!top) node.update();
    return;
  }
  if (!node.children) return;
  for (let i = 0; i < kids.length; i++) {
    const child = node.children[i];
    const data = kids[i];
    updateTreeNode(child, data, synced.types);
    if (!child.expanded && data.lazy && emptiedWhileExpanded.delete(child.key)) {
      // It was open when it became empty (e.g. its only child was moved away) and has children again (e.g. undo)
      child.resetLazy();
      await child.setExpanded(true);
    } else if (child.expanded) {
      await syncChildren(synced, child, view);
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
