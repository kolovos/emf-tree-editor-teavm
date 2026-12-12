/*
 * The metamodels panel: while editing models, the metamodels they conform to are shown read-only in a second tree
 * under the first. Selecting in it shows the same properties view, where nothing can be changed. Go to Type in the
 * models' context menu reveals an element's class here (opening the panel). It is hidden until shown, and
 * whether it is shown is remembered. Both this tree and the metamodels being edited can show the features that
 * classes inherit, and the panel can list classifiers and features alphabetically.
 */
import type { SlIconButton, SlTooltip } from "@shoelace-style/shoelace";
import type { Wunderbaum } from "wunderbaum";
import type { WunderbaumNode } from "wb_node";
import type { InitWunderbaumOptions } from "wb_options";
import { api } from "./api/java";
import type { NodeJson } from "./api/types";
import { menuItem, showMenu } from "./menu/popup";
import { showProperties } from "./properties/view";
import { editor } from "./state";
import { setShowInherited, setSortMetamodels, showInherited, sortMetamodels } from "./prefs";
import { renderFeature, toTreeNode } from "./tree/nodes";
import { refreshTree } from "./tree/refresh";
import { $ } from "./util/dom";
import { error } from "./util/notify";
import { closeSplit, isSplitOpen, openSplit } from "./util/split";
import { viewXmi } from "./xmi-view";

const SHOWN_KEY = "emf-editor-show-metamodels";

/** Whether the user wants the metamodels shown with models: only once they showed them. */
function wanted(): boolean {
  return localStorage.getItem(SHOWN_KEY) === "true";
}

const modelMode = () => editor.info?.mode === "model";

/** Sets the panel up for the files just opened: shown in model mode if wanted, and never for metamodels. */
export function resetMetamodels(): void {
  api.setShowInherited(showInherited());
  $("toggle-inherited").parentElement!.hidden = modelMode();
  updateInheritedToggles();
  $("toggle-metamodels").parentElement!.hidden = !modelMode();
  destroyTree();
  if (modelMode() && wanted()) showPanel();
  else closeSplit("left-split");
  updateToggle();
}

/** Builds the tree again, e.g. after metamodels were added. */
export function reloadMetamodels(): void {
  if (isSplitOpen("left-split")) {
    destroyTree();
    createTree();
  }
}

function showPanel(): void {
  openSplit("left-split", 65);
  if (!editor.metamodelTree) createTree();
}

function setShown(shown: boolean): void {
  localStorage.setItem(SHOWN_KEY, String(shown));
  if (shown) showPanel();
  else {
    closeSplit("left-split");
    destroyTree();
  }
  updateToggle();
}

function updateToggle(): void {
  const on = isSplitOpen("left-split");
  $<SlIconButton>("toggle-metamodels").classList.toggle("on", on);
  $<SlTooltip>("toggle-metamodels-tip").content = on ? "Hide the metamodels" : "Show the metamodels";
}

function destroyTree(): void {
  if (!editor.metamodelTree) return;
  editor.metamodelTree.destroy();
  editor.metamodelTree = null;
  const fresh = document.createElement("div");
  fresh.id = "metamodel-tree";
  fresh.className = "wb-skeleton wb-initializing wb-no-select";
  $("metamodel-tree").replaceWith(fresh);
}

/** Metamodel elements are shown without their types, as in the metamodel editor (Ecore's labels leave them out). */
const untyped = (data: NodeJson) => toTreeNode(data, false);

/** What is sorted together: classifiers, a class's own features, and the features it inherits. */
function sortGroup(data: NodeJson): string | null {
  const type = (data.type ?? "").replace(/\s/g, "");
  if (/^E(Class|Enum|DataType)$/.test(type)) return "classifier";
  if (/^E(Attribute|Reference)$/.test(type)) return data.inheritedFrom ? "inherited" : "feature";
  return null;
}

/**
 * The children of an object in the panel: alphabetical within each group if sorting is on. Each group keeps the
 * places its members had, so e.g. annotations and operations stay where they were, and inherited features after
 * the class's own.
 */
function metamodelChildren(key: string): NodeJson[] {
  const kids = api.children(key);
  if (!sortMetamodels()) return kids;
  const byName = (a: NodeJson, b: NodeJson) =>
    (a.name || a.title).localeCompare(b.name || b.title, undefined, { sensitivity: "base", numeric: true });
  const groups = new Map<string, NodeJson[]>();
  for (const k of kids) {
    const g = sortGroup(k);
    if (g) groups.set(g, [...(groups.get(g) ?? []), k]);
  }
  for (const list of groups.values()) list.sort(byName);
  return kids.map((k) => {
    const g = sortGroup(k);
    return g ? groups.get(g)!.shift()! : k;
  });
}

const syncedMetamodels = () => editor.metamodelTree && ({
  tree: editor.metamodelTree, top: api.metamodelRoots, toNode: untyped, types: false, children: metamodelChildren,
});

function createTree(): void {
  const source = api.metamodelRoots().map((r) => ({
    ...toTreeNode(r, false), lazy: false, expanded: true, children: metamodelChildren(r.key).map(untyped),
  }));
  const options: InitWunderbaumOptions = {
    element: "#metamodel-tree",
    id: "emf-metamodel-tree",
    source,
    rowHeightPx: 26,
    selectMode: "single",
    checkbox: false,
    quicksearch: true,
    iconMap: "bootstrap",
    scrollIntoViewOnExpandClick: false,
    lazyLoad: (e) => metamodelChildren(e.node.key).map(untyped),
    activate: (e) => {
      // The models' tree keeps its selection, for commands, but no longer shows the properties
      if (editor.tree) deactivate(editor.tree);
      showProperties(e.node.key);
    },
    render: (e) => renderFeature(e.node, e.nodeElem),
  };
  editor.metamodelTree = new mar10.Wunderbaum(options);
  // Open each metamodel's packages, so that their classes show
  setTimeout(() => {
    for (const resource of editor.metamodelTree?.root.children ?? []) {
      for (const pkg of resource.children ?? []) pkg.setExpanded(true).catch(() => {});
    }
  }, 0);
  $("metamodel-tree").addEventListener("contextmenu", onContextMenu);
}

/** Called when a node of the models' tree becomes active: the metamodels' tree no longer shows the properties. */
export function deactivateMetamodelNode(): void {
  if (editor.metamodelTree) deactivate(editor.metamodelTree);
}

/** Leaves a tree with no active node. (Wunderbaum's setActive(false) does nothing to the active node.) */
function deactivate(tree: Wunderbaum): void {
  const active = tree.getActiveNode();
  if (!active) return;
  (tree as unknown as { _setActiveNode(node: WunderbaumNode | null): void })._setActiveNode(null);
  active.update();
}

/** The context menu of the metamodels: only what does not change them. */
function onContextMenu(e: MouseEvent): void {
  const node = mar10.Wunderbaum.getNode(e);
  if (!node) return;
  e.preventDefault();
  if (!node.isActive()) node.setActive(true);
  const html = `<sl-menu>${menuItem("xmi", "View XMI", { iconName: "filetype-xml" })}</sl-menu>`;
  showMenu(html, e.clientX, e.clientY, () => viewXmi(node.key));
}

/** Shows a model element's class in the metamodels, opening the panel if needed. */
export async function goToType(key: string): Promise<void> {
  const result = api.typePath(key);
  if (!result.ok || !result.path) {
    error(result.error);
    return;
  }
  if (!isSplitOpen("left-split")) setShown(true);
  const tree = editor.metamodelTree;
  if (!tree) return;
  let node: WunderbaumNode | null = null;
  for (let i = 0; i < result.path.length; i++) {
    node = tree.findKey(result.path[i]);
    if (!node) return;
    if (i < result.path.length - 1 && !node.expanded) await node.setExpanded(true);
  }
  if (!node) return;
  await node.setActive(true);
  node.scrollIntoView();
  node.setFocus();
}

/** Shows or hides the features that classes inherit, in the metamodels being edited or shown beside the models. */
async function toggleInherited(): Promise<void> {
  setShowInherited(!showInherited());
  api.setShowInherited(showInherited());
  updateInheritedToggles();
  if (!modelMode()) await refreshTree();
  const synced = syncedMetamodels();
  if (synced) await refreshTree(synced);
}

/** Sorts the metamodels panel alphabetically, or shows the metamodels' own order. */
async function toggleSort(): Promise<void> {
  setSortMetamodels(!sortMetamodels());
  updateSortToggle();
  const synced = syncedMetamodels();
  if (synced) await refreshTree(synced);
}

function updateSortToggle(): void {
  const on = sortMetamodels();
  $("metamodels-sort").classList.toggle("on", on);
  $<SlTooltip>("metamodels-sort-tip").content = on ? "Show in the metamodels' order" : "Sort alphabetically";
}

function updateInheritedToggles(): void {
  const on = showInherited();
  for (const id of ["toggle-inherited", "metamodels-inherited"]) {
    $(id).classList.toggle("on", on);
    $<SlTooltip>(id + "-tip").content = on ? "Hide inherited features" : "Show inherited features";
  }
}

export function setupMetamodels(): void {
  $("toggle-inherited").addEventListener("click", toggleInherited);
  $("metamodels-inherited").addEventListener("click", toggleInherited);
  $("metamodels-sort").addEventListener("click", toggleSort);
  updateSortToggle();
  $("toggle-metamodels").addEventListener("click", () => setShown(!isSplitOpen("left-split")));
  $("metamodels-close").addEventListener("click", () => setShown(false));
}
