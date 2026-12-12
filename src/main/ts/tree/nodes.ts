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
  /** A resource's URI; only resources have one. */
  uri?: string;
  /** For an inherited feature, the class that declares it. */
  inheritedFrom?: string;
}

export function emfData(node: WunderbaumNode): EmfNodeData {
  return node.data as EmfNodeData;
}

/** Whether a node is a resource, at the top of the tree. */
export function isResource(node: WunderbaumNode): boolean {
  return emfData(node).uri !== undefined;
}

/** The Wunderbaum source for an object; types says whether to show its type, by default as the user chose. */
export function toTreeNode(data: NodeJson, types = showTypes()): WbNodeData {
  const node: WbNodeData & EmfNodeData = {
    key: data.key, title: nodeTitle(data, types), icon: treeIcon(data.icon), iconPath: data.icon,
    label: data.title, emfType: data.type, name: data.name,
  };
  if (data.feature) node.feature = data.feature;
  if (data.uri) node.uri = data.uri;
  if (data.inheritedFrom) {
    node.inheritedFrom = data.inheritedFrom;
    node.classes = "inherited";
  }
  node.tooltip = tooltip(data);
  if (data.lazy) node.lazy = true;
  return node;
}

/** Brings an existing node in line with the object's data; returns whether anything changed. */
export function updateTreeNode(node: WunderbaumNode, data: NodeJson, types = showTypes()): boolean {
  const current = emfData(node);
  if (current.label === data.title && current.iconPath === data.icon && current.feature === data.feature
    && current.uri === data.uri) return false;
  node.title = nodeTitle(data, types);
  node.icon = treeIcon(data.icon);
  Object.assign(current, {
    iconPath: data.icon, label: data.title, emfType: data.type, name: data.name, feature: data.feature, uri: data.uri,
  });
  node.tooltip = tooltip(data);
  node.update();
  return true;
}

/** The title shown in the tree: with or without the element's type, but always the type if it has no other label. */
export function nodeTitle(data: { title?: string; label?: string; type?: string; emfType?: string; name?: string },
  types = showTypes()): string {
  const type = data.emfType ?? data.type;
  if (!type) return data.title ?? data.label ?? "";
  if (!data.name) return type;
  return types ? `${type} ${data.name}` : data.name;
}

/** A resource's URI, or an object's full label, with the type, and the containing feature. */
function tooltip(data: NodeJson): string | undefined {
  if (data.uri) return data.uri;
  if (data.inheritedFrom) return `${data.title} (inherited from ${data.inheritedFrom})`;
  if (!data.type) return undefined;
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
  // An inherited feature always says where it comes from
  const inheritedFrom = emfData(node).inheritedFrom;
  const feature = inheritedFrom ? `from ${inheritedFrom}` : showFeatures() ? emfData(node).feature : null;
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
  for (const t of [editor.tree, editor.metamodelTree]) t?.visit((n) => { n.update(); });
}

/** Re-titles the nodes after element types were turned on or off. */
export function retitle(): void {
  // The metamodels beside the models are always shown without types, as in the metamodel editor
  editor.tree?.visit((n) => { if (emfData(n).emfType) n.setTitle(nodeTitle(emfData(n))); });
}
