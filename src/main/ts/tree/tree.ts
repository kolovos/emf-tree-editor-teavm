/** The tree of the open resources, with Wunderbaum: lazily loaded children, multi-selection, and drag and drop. */
import type { WunderbaumNode } from "wb_node";
import type { InitWunderbaumOptions } from "wb_options";
import { api } from "../api/java";
import { onTreeKey } from "../keyboard";
import { updateElementParam, revealElement } from "../links";
import { onContextMenu } from "../menu/context-menu";
import { deactivateMetamodelNode } from "../metamodels";
import { showProperties } from "../properties/view";
import { editor, info } from "../state";
import { $ } from "../util/dom";
import { dndOptions } from "./dnd";
import { renderFeature, toTreeNode } from "./nodes";
import { detach } from "./refresh";
import { clearSelection, selectRange, updateSelectionInfo } from "./selection";

/** Builds the tree for the open resources, one top-level node each, replacing the previous tree. */
export function createTree(): void {
  if (editor.tree) {
    editor.tree.destroy();
    const fresh = document.createElement("div");
    fresh.id = "tree";
    fresh.className = "wb-skeleton wb-initializing wb-no-select";
    $("tree").replaceWith(fresh);
  }
  // The resources being edited, expanded, with their children loaded
  const source = info().roots.map((r) => ({
    ...toTreeNode(r), lazy: false, expanded: true, children: api.children(r.key).map((n) => toTreeNode(n)),
  }));
  const options: InitWunderbaumOptions & { autoActivate: boolean } = {
    element: "#tree",
    id: "emf-tree",
    source,
    rowHeightPx: 26,
    selectMode: "multi",
    checkbox: false,
    quicksearch: true,
    iconMap: "bootstrap",
    autoActivate: true, // keyboard navigation activates nodes (missing from Wunderbaum's types)
    scrollIntoViewOnExpandClick: false,
    lazyLoad: (e) => {
      const kids = api.children(e.node.key);
      detach(kids.map((k) => k.key));
      return kids.map((n) => toTreeNode(n));
    },
    activate: (e) => {
      const ev = e.event as MouseEvent | KeyboardEvent | undefined;
      if (!ev || !(ev.ctrlKey || ev.metaKey || ev.shiftKey)) selectOnly(e.node);
      deactivateMetamodelNode();
      showProperties(e.node.key);
      updateElementParam(e.node.key);
    },
    click: (e) => {
      const ev = e.event;
      const node = e.node;
      if ((e.info.region as string) === "expander" || !node) return;
      // Ctrl/⌘-click toggles an object in the selection; shift-click selects a range
      if (ev.ctrlKey || ev.metaKey) {
        node.setSelected(!node.isSelected());
      } else if (ev.shiftKey && editor.anchorKey) {
        selectRange(editor.anchorKey, node.key);
      } else {
        return;
      }
      node.setActive(true, { noEvents: true });
      showProperties(node.key);
      updateSelectionInfo();
      return false;
    },
    select: () => updateSelectionInfo(),
    render: (e) => renderFeature(e.node, e.nodeElem),
    keydown: (e) => onTreeKey(e.event),
    dnd: dndOptions(),
  };
  editor.tree = new mar10.Wunderbaum(options);
  // Show the element named by ?element=, or else the first object, as EMF's editor does
  setTimeout(revealInitialElement, 0);
  $("tree").addEventListener("contextmenu", onContextMenu);
}

function selectOnly(node: WunderbaumNode): void {
  clearSelection();
  node.setSelected(true);
  editor.anchorKey = node.key;
}

async function revealInitialElement(): Promise<void> {
  const fragment = editor.pendingElement;
  editor.pendingElement = null;
  // Open each resource's first object, as EMF's editor does
  const resources = editor.tree?.root.children ?? [];
  for (const resource of resources) resource.children?.[0]?.setExpanded(true).catch(() => {});
  if (fragment && await revealElement(fragment)) return;
  const top = resources[0];
  const first = top?.children?.[0] ?? top;
  if (first) first.setActive(true);
}
