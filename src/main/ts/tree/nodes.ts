/*
 * Tree nodes for the objects that the Java side describes (NodeJson). Wunderbaum keeps extra properties in
 * node.data; those used here are described by EmfNodeData.
 */
import type { WbNodeData } from "types";
import type { WunderbaumNode } from "wb_node";
import type { NodeJson } from "../api/types";
import { showFeatures, showTypes } from "../prefs";
import { editor } from "../state";
import { treeIcon } from "../util/icons";

/** What a tree node keeps in node.data. ("type" is Wunderbaum's own, so the EMF type is emfType.) */
export interface EmfNodeData {
  /** EMF's full label, to detect label changes. */
  label: string;
  iconPath: string | null;
  emfType?: string;
  name?: string;
  feature?: string;
}

export function emfData(node: WunderbaumNode): EmfNodeData {
  return node.data as EmfNodeData;
}

/** The Wunderbaum source for an object. */
export function toTreeNode(data: NodeJson): WbNodeData {
  const node: WbNodeData & EmfNodeData = {
    key: data.key, title: nodeTitle(data), icon: treeIcon(data.icon), iconPath: data.icon,
    label: data.title, emfType: data.type, name: data.name,
  };
  if (data.feature) node.feature = data.feature;
  if (data.type) node.tooltip = featureTooltip(data);
  if (data.lazy) node.lazy = true;
  return node;
}

/** Brings an existing node in line with the object's data; returns whether anything changed. */
export function updateTreeNode(node: WunderbaumNode, data: NodeJson): boolean {
  const current = emfData(node);
  if (current.label === data.title && current.iconPath === data.icon && current.feature === data.feature) return false;
  node.title = nodeTitle(data);
  node.icon = treeIcon(data.icon);
  Object.assign(current, { iconPath: data.icon, label: data.title, emfType: data.type, name: data.name, feature: data.feature });
  node.tooltip = data.type ? featureTooltip(data) : undefined;
  node.update();
  return true;
}

/** The title shown in the tree: with or without the element's type, but always the type if it has no other label. */
export function nodeTitle(data: { title?: string; label?: string; type?: string; emfType?: string; name?: string }): string {
  const type = data.emfType ?? data.type;
  if (!type) return data.title ?? data.label ?? "";
  if (!data.name) return type;
  return showTypes() ? `${type} ${data.name}` : data.name;
}

/** The full label, with the type, and the containing feature. */
function featureTooltip(data: NodeJson): string {
  const full = data.name ? `${data.type} ${data.name}` : data.type ?? data.title;
  return data.feature ? `${full} (in ${data.feature})` : full;
}

/**
 * Shows the containing feature after the title, if feature labels are on. Called whenever Wunderbaum renders a row.
 * The label goes inside the title element: Wunderbaum sizes that to fill the row, so anything after it is clipped.
 */
export function renderFeature(node: WunderbaumNode, nodeElem: HTMLElement): void {
  const titleElem = nodeElem.querySelector(":scope > .wb-title");
  if (!titleElem) return;
  let label = titleElem.querySelector<HTMLElement>(":scope > .wb-feature");
  const feature = showFeatures() ? emfData(node).feature : null;
  if (!feature) {
    label?.remove();
    return;
  }
  if (!label) {
    label = document.createElement("span");
    label.className = "wb-feature";
    titleElem.append(label);
  }
  label.textContent = feature;
}

/** Re-renders the rows after the feature labels were turned on or off. */
export function rerenderFeatures(): void {
  editor.tree?.visit((n) => { n.update(); });
}

/** Re-titles the nodes after element types were turned on or off. */
export function retitle(): void {
  editor.tree?.visit((n) => { if (emfData(n).emfType) n.setTitle(nodeTitle(emfData(n))); });
}
