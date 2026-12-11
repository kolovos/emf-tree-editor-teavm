/*
 * The EMF tree editor's user interface. All EMF work (loading, item providers, commands, undo,
 * saving) happens in Java compiled by TeaVM (teavm/classes.js), whose exported emf* functions
 * return JSON. This script renders the results with Wunderbaum (tree) and Shoelace (everything
 * else), and turns user actions into calls of those functions.
 *
 * Parameters: ?metamodel=<url>&model=<url>. Without them, files are opened from the welcome page.
 */
"use strict";

// ------------------------------------------------------------------ Java API

const api = {
  open: (mmName, mmText, modelName, modelText) => JSON.parse(emfOpen(mmName, mmText, modelName, modelText)),
  // A new metamodel when mmText is null, otherwise a new model conforming to the metamodel
  create: (mmName, mmText) => JSON.parse(emfNew(mmName ?? "", mmText ?? "")),
  children: (key) => JSON.parse(emfChildren(key)),
  properties: (key) => JSON.parse(emfProperties(key)),
  menu: (keys) => JSON.parse(emfMenu(JSON.stringify(keys))),
  state: () => JSON.parse(emfState()),
  createChild: (index, sibling) => JSON.parse(emfCreateChild(index, sibling)),
  delete: (keys) => JSON.parse(emfDelete(JSON.stringify(keys))),
  cut: (keys) => JSON.parse(emfCut(JSON.stringify(keys))),
  copy: (keys) => JSON.parse(emfCopy(JSON.stringify(keys))),
  paste: (key, feature) => JSON.parse(emfPaste(key, feature ?? "")),
  dropFeatures: (target, keys) => JSON.parse(emfDropFeatures(target, JSON.stringify(keys))).features || [],
  undo: () => JSON.parse(emfUndo()),
  redo: () => JSON.parse(emfRedo()),
  canDrop: (target, where, copy, keys) => emfCanDrop(target, where, copy, JSON.stringify(keys)),
  drop: (target, where, copy, keys, feature) => JSON.parse(emfDrop(target, where, copy, JSON.stringify(keys), feature ?? "")),
  setText: (key, id, text) => JSON.parse(emfSetText(key, id, text)),
  setBoolean: (key, id, value) => JSON.parse(emfSetBoolean(key, id, value)),
  setChoice: (key, id, index) => JSON.parse(emfSetChoice(key, id, index)),
  setList: (key, id, items) => JSON.parse(emfSetList(key, id, JSON.stringify(items))),
  reset: (key, id) => JSON.parse(emfReset(key, id)),
  save: () => JSON.parse(emfSave()),
  fragment: (key) => JSON.parse(emfFragment(key)).fragment,
  locate: (fragment) => JSON.parse(emfLocate(fragment)),
};

// ------------------------------------------------------------------ helpers

const $ = (id) => document.getElementById(id);
const isMac = /Mac|iPhone|iPad/.test(navigator.platform);
const MOD = isMac ? "⌘" : "Ctrl+";

function escapeHtml(text) {
  return String(text ?? "").replace(/[&<>"']/g, (c) =>
    ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" })[c]);
}

/** A hue for a class name, as EMF tints the reflective editor's generic item icon per class. */
function hueOf(name) {
  let hash = 0;
  for (const c of name) hash = (hash * 31 + c.charCodeAt(0)) | 0;
  return Math.abs(hash) % 360;
}

/** Splits an icon path into the image and the class whose hue tints it (only EMF's generic Item.gif). */
function tint(icon) {
  const [path, fragment] = icon.split("#");
  return [path, path.endsWith("/Item.gif") ? fragment : null];
}

/** An <img> (HTML) for an icon path from the API; "Item.gif#Book" is tinted for class Book. */
function iconHtml(icon, cls = "choice-icon") {
  if (!icon) return "";
  const [path, fragment] = tint(icon);
  const style = fragment ? ` style="filter: hue-rotate(${hueOf(fragment)}deg) saturate(1.6)"` : "";
  return `<img class="${cls}" src="${escapeHtml(path)}" alt=""${style}>`;
}

/** Wunderbaum's icon option for an icon path: HTML so that a class tint can be applied. */
function treeIcon(icon) {
  if (!icon) return false;
  const [path, fragment] = tint(icon);
  const filter = fragment ? `filter: hue-rotate(${hueOf(fragment)}deg) saturate(1.6);` : "";
  return `<i class="wb-icon" style="background-image: url('${escapeHtml(path)}');${filter}"></i>`;
}

function toast(message, variant = "primary", icon = "info-circle", duration = 4000) {
  const alert = Object.assign(document.createElement("sl-alert"), {
    variant, closable: true, duration,
    innerHTML: `<sl-icon slot="icon" name="${icon}"></sl-icon>${escapeHtml(message)}`,
  });
  document.body.append(alert);
  customElements.whenDefined("sl-alert").then(() => alert.toast());
}

function error(message) {
  toast(message, "danger", "exclamation-octagon", 6000);
}

function setStatus(text) {
  $("status").textContent = text;
}

// ------------------------------------------------------------------ editor state

let tree = null;          // Wunderbaum
let info = null;          // from emfOpen: {mode, fileName, metamodelName, root, state, warnings}
let propertiesKey = null; // key of the object shown in the properties view
let anchorKey = null;     // start of shift-click range selection
let dragKeys = [];        // keys being dragged
// Whether the tree shows element types. Per mode, defaulting to EMF's editors: types in models, not in metamodels.
const typesKey = () => "emf-editor-show-types-" + (info?.mode || "model");
function showTypes() {
  const stored = localStorage.getItem(typesKey());
  return stored == null ? info?.mode !== "metamodel" : stored === "true";
}
let showFeatures = localStorage.getItem("emf-editor-show-features") !== "false"; // feature labels in the tree
let pendingElement = null; // ?element=<URI fragment> to reveal once the tree is built
const emptiedWhileExpanded = new Set(); // nodes that were open when they lost their last child, to reopen if refilled

/** The keys of the selected nodes: the selected ones, or else the active one. */
function selectedKeys() {
  if (!tree) return [];
  const selected = tree.getSelectedNodes().map((n) => n.key);
  if (selected.length) return selected;
  return tree.getActiveNode() ? [tree.getActiveNode().key] : [];
}

function nodeData(node) {
  return { key: node.key, title: node.title, icon: treeIcon(node.icon), lazy: !!node.lazy, iconPath: node.icon };
}

// ------------------------------------------------------------------ opening

async function start() {
  if (window.teavmLoadError || typeof emfOpen !== "function") {
    $("loading-text").textContent =
      "Could not load teavm/classes.js. Build it with mvn package and serve target/webapp over HTTP.";
    $("loading").querySelector("sl-spinner").hidden = true;
    return;
  }
  setupToolbar();
  setupWelcome();
  setupTheme();
  const params = new URLSearchParams(location.search);
  const metamodelUrl = params.get("metamodel");
  const modelUrl = params.get("model");
  pendingElement = params.get("element");
  if (!metamodelUrl) {
    if (modelUrl) error("A model was given without its metamodel: add ?metamodel=<url>.");
    showWelcome();
    return;
  }
  // "new" stands for a document that does not exist yet
  const NEW = "new";
  if (metamodelUrl === NEW) {
    if (modelUrl) {
      showWelcome();
      showProblems("A new model needs an existing metamodel.",
        ["Give the metamodel's URL with ?metamodel=<url>&model=new, or leave out the model to create a new metamodel."]);
      return;
    }
    openNew(null, null);
    return;
  }
  $("loading-text").textContent = "Loading " + [metamodelUrl, modelUrl === NEW ? null : modelUrl].filter(Boolean).join(" and ") + "…";
  try {
    if (modelUrl === NEW) {
      openNew(fileName(metamodelUrl), await fetchText(metamodelUrl));
      return;
    }
    const [mmText, modelText] = await Promise.all([fetchText(metamodelUrl), modelUrl ? fetchText(modelUrl) : null]);
    openFiles(fileName(metamodelUrl), mmText, modelUrl ? fileName(modelUrl) : null, modelText);
  } catch (e) {
    showWelcome();
    showProblems("The files could not be loaded.", [String(e.message || e)]);
  }
}

async function fetchText(url) {
  let response;
  try {
    response = await fetch(url);
  } catch (e) {
    throw new Error(`Could not fetch ${url}: ${e.message}. If it is on another site, that site must allow cross-origin requests (CORS).`);
  }
  if (!response.ok) throw new Error(`Could not fetch ${url}: ${response.status} ${response.statusText}`);
  return response.text();
}

function fileName(url) {
  try {
    const path = new URL(url, location.href).pathname;
    return decodeURIComponent(path.substring(path.lastIndexOf("/") + 1)) || "model.xmi";
  } catch (e) {
    return url;
  }
}

/** Opens files given as text. Returns whether they could be opened. */
function openFiles(mmName, mmText, modelName, modelText) {
  const result = api.open(mmName, mmText, modelName ?? "", modelText ?? "");
  if (result.error) {
    if (!info) showWelcome();
    showProblems(result.error, result.problems || []);
    return false;
  }
  info = result;
  showEditor();
  if (info.warnings && info.warnings.length) {
    toast(`Opened with ${info.warnings.length} warning(s): ${info.warnings[0]}`, "warning", "exclamation-triangle", 8000);
  }
  return true;
}

/** Opens a new metamodel (mmText null) or a new, empty model conforming to the metamodel. */
function openNew(mmName, mmText) {
  const result = api.create(mmName, mmText);
  if (result.error) {
    if (!info) showWelcome();
    showProblems(result.error, result.problems || []);
    return false;
  }
  info = result;
  showEditor();
  if (result.mode === "model") {
    toast(`Right-click ${result.fileName} and choose New Child to add a root object.`, "primary", "info-circle", 8000);
  }
  return true;
}

function showProblems(message, problems) {
  $("problems-message").textContent = message;
  $("problems-list").innerHTML = problems.map((p) => `<li>${escapeHtml(p)}</li>`).join("");
  $("problems-dialog").show();
}

// ------------------------------------------------------------------ welcome page

const chosen = { metamodel: null, model: null };

function showWelcome() {
  $("welcome-cancel").hidden = !info;
  $("loading").hidden = true;
  $("editor").hidden = true;
  $("welcome").hidden = false;
}

// The document being edited stays open behind the open page until other files are opened, so Cancel can return to it
let editingView = null;

function showOpenPage() {
  editingView = info ? { search: location.search, title: document.title } : null;
  chosen.metamodel = chosen.model = null;
  $("metamodel-file-name").textContent = $("model-file-name").textContent = "No file chosen";
  $("metamodel-file").value = $("model-file").value = "";
  $("welcome-open").disabled = $("welcome-new-model").disabled = true;
  $("document").hidden = true;
  $("save-button").disabled = true;
  $("undo-button").disabled = $("redo-button").disabled = true;
  history.replaceState(null, "", location.pathname);
  document.title = "EMF Tree Editor";
  showWelcome();
}

function cancelOpen() {
  if (!info || !editingView) return;
  history.replaceState(null, "", location.pathname + editingView.search);
  document.title = editingView.title;
  editingView = null;
  $("welcome").hidden = true;
  $("editor").hidden = false;
  $("document").hidden = false;
  $("save-button").disabled = false;
  updateState(api.state());
}

/** Asks before replacing a document that has unsaved changes. */
function confirmDiscard() {
  return !info || !window.editorDirty || confirm("Discard unsaved changes and open other files?");
}

function setupWelcome() {
  const pick = (which) => (e) => {
    const file = e.target.files[0];
    if (file) choose(which, file);
  };
  $("metamodel-file").addEventListener("change", pick("metamodel"));
  $("model-file").addEventListener("change", pick("model"));
  $("welcome-open").addEventListener("click", openChosen);
  $("welcome-new-metamodel").addEventListener("click", () => {
    if (!confirmDiscard()) return;
    if (openNew(null, null)) history.replaceState(null, "", location.pathname + "?metamodel=new");
  });
  $("welcome-new-model").addEventListener("click", async () => {
    if (!chosen.metamodel || !confirmDiscard()) return;
    if (openNew(chosen.metamodel.name, await chosen.metamodel.text())) history.replaceState(null, "", location.pathname);
  });

  // Files can be dropped anywhere on the welcome page
  const zone = $("drop-zone");
  const welcome = $("welcome");
  welcome.addEventListener("dragover", (e) => {
    if ([...e.dataTransfer.types].includes("Files")) {
      e.preventDefault();
      zone.classList.add("over");
    }
  });
  welcome.addEventListener("dragleave", (e) => {
    if (!welcome.contains(e.relatedTarget)) zone.classList.remove("over");
  });
  welcome.addEventListener("drop", (e) => {
    e.preventDefault();
    zone.classList.remove("over");
    const files = [...e.dataTransfer.files];
    for (const file of files) {
      const metamodel = /\.(ecore|emf)$/i.test(file.name);
      if (metamodel || (files.length === 1 && !chosen.metamodel)) {
        choose("metamodel", file);
      } else {
        choose("model", file);
      }
    }
  });
}

function choose(which, file) {
  chosen[which] = file;
  $(`${which}-file-name`).textContent = file.name;
  $("welcome-open").disabled = !chosen.metamodel;
  $("welcome-new-model").disabled = !chosen.metamodel;
}

async function openChosen() {
  if (!chosen.metamodel || !confirmDiscard()) return;
  const [mmText, modelText] = await Promise.all([chosen.metamodel.text(), chosen.model ? chosen.model.text() : null]);
  if (openFiles(chosen.metamodel.name, mmText, chosen.model ? chosen.model.name : null, modelText)) {
    // Files from disk have no URL: drop any URL parameters, so that reloading shows the welcome page
    history.replaceState(null, "", location.pathname);
  }
}

// ------------------------------------------------------------------ editor

function showEditor() {
  $("loading").hidden = true;
  $("welcome").hidden = true;
  $("editor").hidden = false;
  $("document").hidden = false;
  $("save-button").disabled = false;
  $("file-name").textContent = info.fileName;
  const mode = $("mode");
  if (info.mode === "model") {
    mode.textContent = "Model · " + info.metamodelName;
    mode.variant = "primary";
    document.title = info.fileName + " – EMF Tree Editor";
  } else {
    mode.textContent = "Metamodel";
    mode.variant = "success";
    document.title = info.fileName + " (metamodel) – EMF Tree Editor";
  }
  propertiesKey = null;
  anchorKey = null;
  updateTypeToggle();
  createTree();
  updateState(info.state);
  setStatus(info.mode === "model"
    ? "Editing a model. The metamodel cannot be changed."
    : "Editing the metamodel. Save downloads it as Ecore and as Emfatic.");
}

function createTree() {
  if (tree) {
    tree.destroy?.();
    const fresh = document.createElement("div");
    fresh.id = "tree";
    fresh.className = "wb-skeleton wb-initializing wb-no-select";
    $("tree").replaceWith(fresh);
  }
  const root = info.root;
  const rootChildren = api.children(root.key).map(toTreeNode);
  tree = new mar10.Wunderbaum({
    element: "#tree",
    id: "emf-tree",
    source: [{ ...toTreeNode(root), lazy: false, expanded: true, children: rootChildren }],
    rowHeightPx: 26,
    selectMode: "multi",
    checkbox: false,
    quicksearch: true,
    iconMap: "bootstrap",
    autoActivate: true,
    scrollIntoViewOnExpandClick: false,
    lazyLoad: (e) => {
      const kids = api.children(e.node.key);
      detach(kids.map((k) => k.key));
      return kids.map(toTreeNode);
    },
    activate: (e) => {
      if (!e.event || !(e.event.ctrlKey || e.event.metaKey || e.event.shiftKey)) {
        clearSelection();
        e.node.setSelected(true);
        anchorKey = e.node.key;
      }
      showProperties(e.node.key);
      updateElementParam(e.node.key);
    },
    click: (e) => {
      const ev = e.event;
      if (e.targetType === "expander") return;
      if (ev.ctrlKey || ev.metaKey) {
        e.node.setSelected(!e.node.isSelected());
        e.node.setActive(true, { noEvents: true });
        showProperties(e.node.key);
        updateSelectionInfo();
        return false;
      }
      if (ev.shiftKey && anchorKey) {
        selectRange(anchorKey, e.node.key);
        e.node.setActive(true, { noEvents: true });
        showProperties(e.node.key);
        updateSelectionInfo();
        return false;
      }
    },
    select: () => updateSelectionInfo(),
    render: (e) => renderFeature(e.node, e.nodeElem),
    keydown: (e) => onTreeKey(e),
    dnd: {
      effectAllowed: "copyMove",
      dropEffectDefault: "move",
      guessDropEffect: true,
      // Wunderbaum judges "void" moves (next to itself, onto its parent) by tree position, which is wrong when an
      // object's neighbours or parent are in another containment feature: dropping there changes its feature.
      // The editor refuses drops that would change nothing (api.canDrop) instead.
      preventVoidMoves: false,
      preventRecursion: true,
      preventLazyParents: false,
      preventForeignNodes: true,
      serializeClipboardData: false,
      autoExpandMS: 800,
      dragStart: (e) => {
        if (e.node.key === info.root.key) return false;
        const keys = selectedKeys();
        dragKeys = keys.includes(e.node.key) ? keys : [e.node.key];
        e.event.dataTransfer.effectAllowed = "copyMove";
        // See app.css: makes drop positions (before/on/after) depend on the row, not the part of it under the pointer.
        // Not during dragstart itself: Chrome cancels a drag whose source changes then.
        setTimeout(() => { if (dragKeys.length) $("tree").classList.add("dragging-nodes"); }, 0);
        return true;
      },
      dragEnter: (e) => {
        const copy = isCopyDrag(e.event);
        const regions = ["before", "over", "after"].filter((r) =>
          !(dragKeys.includes(e.node.key)) && api.canDrop(e.node.key, r === "over" ? "on" : r, copy, dragKeys));
        return regions.length ? regions : false;
      },
      dragOver: (e) => {
        e.event.dataTransfer.dropEffect = isCopyDrag(e.event) ? "copy" : "move";
      },
      drop: async (e) => {
        $("tree").classList.remove("dragging-nodes");
        // A drop can arrive without a region if the pointer never settled on the target
        if (!e.region || !dragKeys.length) return;
        const copy = e.suggestedDropEffect === "copy" || isCopyDrag(e.event);
        const where = e.region === "over" ? "on" : e.region;
        const keys = dragKeys;
        const target = e.node.key;
        dragKeys = [];
        let feature = null;
        if (where === "on") {
          // When the target has several features that can hold the objects, ask which one
          const features = api.dropFeatures(target, keys);
          if (features.length > 1) {
            feature = await chooseFeature(e.event.clientX, e.event.clientY, copy ? "Copy into" : "Move into", features);
            if (!feature) return;
          }
        }
        afterCommand(api.drop(target, where, copy, keys, feature), copy ? "Copied" : "Moved");
      },
      dragEnd: () => {
        dragKeys = [];
        $("tree").classList.remove("dragging-nodes");
      },
    },
  });
  // Show the element named by ?element=, or else the first object, as EMF's editor does
  setTimeout(async () => {
    const fragment = pendingElement;
    pendingElement = null;
    if (fragment && await revealElement(fragment)) return;
    const first = tree.root.children?.[0]?.children?.[0] || tree.root.children?.[0];
    if (first) {
      first.setExpanded(true).catch(() => {});
      first.setActive(true);
    }
  }, 0);

  const element = $("tree");
  element.addEventListener("contextmenu", onContextMenu);
}

function isCopyDrag(event) {
  return isMac ? event.altKey : event.ctrlKey;
}

function toTreeNode(data) {
  const node = { key: data.key, title: nodeTitle(data), icon: treeIcon(data.icon), iconPath: data.icon,
    label: data.title, emfType: data.type, name: data.name }; // "type" is Wunderbaum's own
  if (data.feature) node.feature = data.feature;
  if (data.type) node.tooltip = featureTooltip(data);
  if (data.lazy) node.lazy = true;
  return node;
}

/** The title shown in the tree: with or without the element's type, but always the type if it has no other label. */
function nodeTitle(data) {
  const type = data.emfType ?? data.type;
  if (!type) return data.title ?? data.label;
  if (!data.name) return type;
  return showTypes() ? `${type} ${data.name}` : data.name;
}

/** The full label, with the type, and the containing feature. */
function featureTooltip(data) {
  const full = data.name ? `${data.type} ${data.name}` : data.type;
  return data.feature ? `${full} (in ${data.feature})` : full;
}

/**
 * Shows the containing feature after the title, if feature labels are on. Called whenever Wunderbaum renders a row.
 * The label goes inside the title element: Wunderbaum sizes that to fill the row, so anything after it is clipped.
 */
function renderFeature(node, nodeElem) {
  const titleElem = nodeElem.querySelector(":scope > .wb-title");
  if (!titleElem) return;
  let label = titleElem.querySelector(":scope > .wb-feature");
  const feature = showFeatures ? node.data.feature : null;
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

function clearSelection() {
  for (const n of tree.getSelectedNodes()) n.setSelected(false);
}

function selectRange(fromKey, toKey) {
  const visible = [];
  tree.visit((n) => {
    visible.push(n);
    if (!n.expanded) return "skip";
  });
  const a = visible.findIndex((n) => n.key === fromKey);
  const b = visible.findIndex((n) => n.key === toKey);
  if (a < 0 || b < 0) return;
  clearSelection();
  for (let i = Math.min(a, b); i <= Math.max(a, b); i++) visible[i].setSelected(true);
}

function updateSelectionInfo() {
  const n = selectedKeys().length;
  $("selection-info").textContent = n > 1 ? `${n} objects selected` : "";
}

// ------------------------------------------------------------------ refreshing after changes

/** Brings the tree in line with the model after a command, keeping expanded nodes expanded. */
async function refreshTree() {
  // Expansion and selection are recorded for the whole tree first, as a command can move
  // objects between parents (drag and drop, cut and paste) and they should stay expanded.
  const view = {
    expanded: new Set(),
    selected: new Set(tree.getSelectedNodes().map((n) => n.key)),
    active: tree.getActiveNode()?.key,
  };
  tree.visit((n) => { if (n.expanded) view.expanded.add(n.key); });
  // The resource node at the top is never replaced
  await syncChildren(tree.root.children[0], view);
}

/**
 * Removes the nodes with the keys from wherever they are in the tree. Wunderbaum keys are
 * unique, so an object that a command moved must leave its old parent before it is added
 * under its new one, which the refresh may visit first.
 */
function detach(keys) {
  for (const key of keys) {
    const existing = tree.findKey(key);
    if (existing) existing.remove();
  }
}

async function syncChildren(node, view) {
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
    if (child.data.label !== data.title || child.data.iconPath !== data.icon || child.data.feature !== data.feature) {
      child.title = nodeTitle(data);
      child.icon = treeIcon(data.icon);
      child.data.iconPath = data.icon;
      child.data.label = data.title;
      child.data.emfType = data.type;
      child.data.name = data.name;
      child.data.feature = data.feature;
      child.tooltip = data.type ? featureTooltip(data) : undefined;
      child.update();
    }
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

async function restoreExpansion(node, expanded) {
  for (const child of node.children || []) {
    if (expanded.has(child.key) && child.lazy !== false) {
      await child.setExpanded(true);
      await restoreExpansion(child, expanded);
    }
  }
}

/** Expands the ancestors on a path of keys, and returns the node at its end. */
async function reveal(path) {
  let node = null;
  for (let i = 0; i < path.length; i++) {
    node = tree.findKey(path[i]);
    if (!node) return null;
    if (i < path.length - 1 && !node.expanded) await node.setExpanded(true);
  }
  return node;
}

// ------------------------------------------------------------------ links to elements

/**
 * Whether the page's URL can reopen the current document, so that it can link to elements in it: the files came
 * from URLs (not uploads) and are not new.
 */
function linkable() {
  const params = new URLSearchParams(location.search);
  const metamodel = params.get("metamodel");
  return !!info && !!metamodel && metamodel !== "new" && params.get("model") !== "new";
}

/** The current URL's query with ?element= set to the fragment, or removed when it is null. */
function searchWithElement(fragment) {
  // Edit the query text rather than re-encoding it with URLSearchParams, so the other parameters stay as written
  let search = location.search.replace(/([?&])element=[^&]*(&|$)/, (m, before, after) => (after ? before : "")).replace(/^\?$/, "");
  if (fragment == null) return search;
  // Keep the characters common in fragments (//@books.1, //Book/title) readable
  const value = encodeURIComponent(fragment).replace(/%2F/g, "/").replace(/%40/g, "@").replace(/%3A/g, ":");
  return (search ? search + "&" : "?") + "element=" + value;
}

/** Keeps ?element= in step with the active element, so the address bar always links to it. */
function updateElementParam(key) {
  if (!linkable()) return;
  const search = searchWithElement(api.fragment(key));
  if (search !== location.search) history.replaceState(null, "", location.pathname + search + location.hash);
}

/** A link to the element, or null if it has none. */
function elementLink(key) {
  const fragment = linkable() ? api.fragment(key) : null;
  return fragment == null ? null : location.origin + location.pathname + searchWithElement(fragment);
}

async function copyLink(key) {
  const link = elementLink(key);
  if (!link) return;
  try {
    await navigator.clipboard.writeText(link);
    toast("Link copied: " + link, "success", "link-45deg");
  } catch (e) {
    showProblems("The link could not be copied to the clipboard.", [link]);
  }
}

/** Reveals and selects the element with the URI fragment; warns and returns false if there is none. */
async function revealElement(fragment) {
  const found = api.locate(fragment);
  const node = found.ok ? await reveal(found.path) : null;
  if (!node) {
    toast(found.error || `Could not show the element ${fragment}.`, "warning", "exclamation-triangle", 8000);
    return false;
  }
  await node.setActive(true);
  node.scrollIntoView();
  return true;
}

/** Handles the result of a command: refresh, then select the affected objects, as EMF does. */
async function afterCommand(result, done) {
  if (!result.ok) {
    error(result.error || "The action failed.");
    return;
  }
  try {
    await refreshTree();
  } catch (e) {
    // Never leave the tree out of step with the model: rebuild it from the resource down
    console.error("Tree refresh failed; rebuilding the tree", e);
    const rootNode = tree.root.children[0];
    rootNode.removeChildren();
    rootNode.addChildren(api.children(rootNode.key).map(toTreeNode));
    await rootNode.setExpanded(true);
  }
  if (result.select && result.select.length) {
    const nodes = [];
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
      anchorKey = last.key;
    }
  }
  const active = tree.getActiveNode();
  showProperties(active ? active.key : propertiesKey);
  // Positional fragments (e.g. //@books.1) change when objects move
  if (active) updateElementParam(active.key);
  updateState(result.state);
  updateSelectionInfo();
  if (done) setStatus(done);
}

function updateTypeToggle() {
  const on = showTypes();
  $("toggle-types").classList.toggle("on", on);
  $("toggle-types-tip").content = on ? "Hide element types" : "Show element types";
}

function updateFeatureToggle() {
  const button = $("toggle-features");
  button.name = showFeatures ? "tags" : "tag";
  button.classList.toggle("on", showFeatures);
  $("toggle-features-tip").content = showFeatures ? "Hide containing features" : "Show containing features";
}

function updateState(state) {
  if (!state) state = api.state();
  $("undo-button").disabled = !state.canUndo;
  $("redo-button").disabled = !state.canRedo;
  $("undo-tip").content = state.canUndo ? `Undo ${state.undoLabel} (${MOD}Z)` : "Undo";
  $("redo-tip").content = state.canRedo ? `Redo ${state.redoLabel} (${isMac ? "⇧⌘Z" : "Ctrl+Y"})` : "Redo";
  $("dirty").hidden = !state.dirty;
  window.editorDirty = state.dirty;
}

// ------------------------------------------------------------------ commands

function undo() {
  afterCommand(api.undo(), "Undone");
}

function redo() {
  afterCommand(api.redo(), "Redone");
}

function cut(keys = selectedKeys()) {
  afterCommand(api.cut(keys), "Cut to the clipboard");
}

function copy(keys = selectedKeys()) {
  const result = api.copy(keys);
  if (!result.ok) error(result.error);
  else {
    updateState(result.state);
    setStatus(`Copied ${keys.length} object(s)`);
  }
}

async function paste(keys = selectedKeys(), feature = null) {
  if (keys.length !== 1) {
    error("Select one object to paste into.");
    return;
  }
  if (!feature) {
    // When the object has several features that can hold the clipboard's objects, ask which one
    const features = api.menu(keys).pasteFeatures || [];
    if (features.length > 1) {
      const row = tree.findKey(keys[0])?.getColElem?.(0) || document.querySelector("#tree .wb-row.wb-active .wb-title");
      const r = row ? row.getBoundingClientRect() : { left: 100, bottom: 100 };
      feature = await chooseFeature(r.left + 24, r.bottom, "Paste into", features);
      if (!feature) return;
    }
  }
  afterCommand(api.paste(keys[0], feature), "Pasted");
}

function remove(keys = selectedKeys()) {
  if (!keys.length || keys.includes(info.root.key)) return;
  afterCommand(api.delete(keys), "Deleted");
}

function save() {
  if (!info) return;
  const result = api.save();
  if (result.ok === false) {
    error(result.error);
    return;
  }
  for (const problem of result.problems || []) error(problem);
  updateState(result.state);
  if (result.files.length === 1) {
    download(result.files[0]);
    setStatus("Saved " + result.files[0].name);
    return;
  }
  // A metamodel: offer Ecore and Emfatic
  $("save-files").innerHTML = "";
  for (const file of result.files) {
    const row = document.createElement("div");
    row.className = "save-file";
    row.innerHTML = `<span>${escapeHtml(file.name)}</span>
      <sl-button size="small"><sl-icon slot="prefix" name="download"></sl-icon>Download</sl-button>`;
    row.querySelector("sl-button").addEventListener("click", () => download(file));
    $("save-files").append(row);
  }
  $("save-both").onclick = () => {
    result.files.forEach((f, i) => setTimeout(() => download(f), i * 300));
    $("save-dialog").hide();
  };
  $("save-dialog").show();
  setStatus("Saved " + result.files.map((f) => f.name).join(" and "));
}

function download(file) {
  const blob = new Blob([file.content], { type: file.type || "application/octet-stream" });
  const url = URL.createObjectURL(blob);
  const a = Object.assign(document.createElement("a"), { href: url, download: file.name });
  document.body.append(a);
  a.click();
  a.remove();
  setTimeout(() => URL.revokeObjectURL(url), 1000);
}

// ------------------------------------------------------------------ keyboard

function shortcut(e) {
  const mod = isMac ? e.metaKey : e.ctrlKey;
  const key = e.key.toLowerCase();
  if (mod && key === "s") return save;
  if (mod && key === "z" && !e.shiftKey) return undo;
  if (mod && ((key === "z" && e.shiftKey) || key === "y")) return redo;
  if (mod && key === "x") return () => cut();
  if (mod && key === "c") return () => copy();
  if (mod && key === "v") return () => paste();
  if (key === "delete" || (isMac && key === "backspace")) return () => remove();
  if (key === "contextmenu" || (e.shiftKey && key === "f10")) return () => {
    const active = tree.getActiveNode();
    const row = active && document.querySelector(`#tree .wb-row.wb-active`);
    const rect = row ? row.getBoundingClientRect() : { left: 100, bottom: 100 };
    openContextMenu(rect.left + 40, rect.bottom);
  };
  return null;
}

function onTreeKey(e) {
  const action = shortcut(e.event);
  if (action) {
    e.event.preventDefault();
    action();
    return false;
  }
}

document.addEventListener("keydown", (e) => {
  if (!info || !tree) return;
  // Leave editing keys to text fields and dialogs
  const target = e.composedPath()[0];
  if (target && (target.closest?.("sl-dialog") || ["INPUT", "TEXTAREA", "SELECT"].includes(target.tagName))) {
    if ((isMac ? e.metaKey : e.ctrlKey) && e.key.toLowerCase() === "s") {
      e.preventDefault();
      save();
    }
    return;
  }
  if ($("tree").contains(document.activeElement)) return; // handled by onTreeKey
  const action = shortcut(e);
  if (action && !(e.key === "Backspace" || e.key === "Delete")) {
    e.preventDefault();
    action();
  }
});

// ------------------------------------------------------------------ context menu

function onContextMenu(e) {
  const node = mar10.Wunderbaum.getNode(e);
  if (!node) return;
  e.preventDefault();
  if (!node.isSelected()) {
    clearSelection();
    node.setSelected(true);
    node.setActive(true, { noEvents: true });
    showProperties(node.key);
    anchorKey = node.key;
  }
  openContextMenu(e.clientX, e.clientY);
}

function menuItem(value, label, { icon = "", disabled = false, shortcutText = "", iconName = "" } = {}) {
  const prefix = icon ? `<span slot="prefix">${iconHtml(icon)}</span>`
    : iconName ? `<sl-icon slot="prefix" name="${iconName}"></sl-icon>` : "";
  const suffix = shortcutText ? `<span slot="suffix" class="shortcut">${escapeHtml(shortcutText)}</span>` : "";
  return `<sl-menu-item value="${escapeHtml(value)}"${disabled ? " disabled" : ""}>${prefix}${escapeHtml(label)}${suffix}</sl-menu-item>`;
}

function submenu(label, iconName, items, prefix) {
  if (!items.length) {
    return `<sl-menu-item disabled><sl-icon slot="prefix" name="${iconName}"></sl-icon>${escapeHtml(label)}</sl-menu-item>`;
  }
  // Items with a group (e.g. EAnnotations for several sources) go in a nested submenu, at the first one's place
  const html = [];
  const groups = new Map();
  for (const a of items) {
    const item = menuItem(prefix + a.index, a.label, { icon: a.icon });
    if (!a.group) {
      html.push(item);
    } else if (groups.has(a.group)) {
      groups.get(a.group).items.push(item);
    } else {
      const group = { icon: a.icon, items: [item] };
      groups.set(a.group, group);
      html.push(() => `<sl-menu-item><span slot="prefix">${iconHtml(group.icon)}</span>${escapeHtml(a.group)}
        <sl-menu slot="submenu">${group.items.join("")}</sl-menu></sl-menu-item>`);
    }
  }
  return `<sl-menu-item><sl-icon slot="prefix" name="${iconName}"></sl-icon>${escapeHtml(label)}
    <sl-menu slot="submenu">${html.map((h) => (typeof h === "function" ? h() : h)).join("")}</sl-menu>
  </sl-menu-item>`;
}

function openContextMenu(x, y) {
  const keys = selectedKeys();
  const menu = api.menu(keys);
  const state = menu.state;
  const link = keys.length === 1 ? elementLink(keys[0]) : null;
  const container = $("context-menu");
  container.innerHTML = `<sl-menu>
    ${submenu("New Child", "plus-square", menu.newChild, "child:")}
    ${submenu("New Sibling", "plus-square-dotted", menu.newSibling, "sibling:")}
    <sl-divider></sl-divider>
    ${menuItem("undo", state.canUndo ? `Undo ${state.undoLabel}` : "Undo", { disabled: !state.canUndo, iconName: "arrow-counterclockwise", shortcutText: MOD + "Z" })}
    ${menuItem("redo", state.canRedo ? `Redo ${state.redoLabel}` : "Redo", { disabled: !state.canRedo, iconName: "arrow-clockwise", shortcutText: isMac ? "⇧⌘Z" : "Ctrl+Y" })}
    <sl-divider></sl-divider>
    ${menuItem("cut", "Cut", { disabled: !menu.canCut, iconName: "scissors", shortcutText: MOD + "X" })}
    ${menuItem("copy", "Copy", { disabled: !menu.canCopy, iconName: "copy", shortcutText: MOD + "C" })}
    ${(menu.pasteFeatures || []).length > 1
      ? `<sl-menu-item><sl-icon slot="prefix" name="clipboard"></sl-icon>Paste Into
          <sl-menu slot="submenu">${menu.pasteFeatures.map((f) => menuItem("paste:" + f.name, f.label)).join("")}</sl-menu></sl-menu-item>`
      : menuItem("paste", "Paste", { disabled: !menu.canPaste, iconName: "clipboard", shortcutText: MOD + "V" })}
    <sl-divider></sl-divider>
    ${menuItem("delete", "Delete", { disabled: !menu.canDelete, iconName: "trash3", shortcutText: isMac ? "⌫" : "Del" })}
    <sl-divider></sl-divider>
    ${menuItem("link", "Copy Link", { disabled: !link, iconName: "link-45deg" })}
  </sl-menu>`;
  showMenuAt(container, x, y);
  const slMenu = container.querySelector("sl-menu");
  slMenu.addEventListener("sl-select", (e) => {
    const value = e.detail.item.value;
    if (!value) return;
    closeContextMenu();
    runMenuAction(value, keys);
  });
  customElements.whenDefined("sl-menu").then(() => slMenu.focus?.());
}

/** Shows the menu container at (x, y), kept on screen. */
function showMenuAt(container, x, y) {
  container.hidden = false;
  // Its size is only known once Shoelace has rendered the items, so place it again then
  const place = () => {
    const rect = container.getBoundingClientRect();
    container.style.left = Math.max(4, Math.min(x, window.innerWidth - rect.width - 8)) + "px";
    container.style.top = Math.max(4, Math.min(y, window.innerHeight - rect.height - 8)) + "px";
  };
  container.style.left = x + "px";
  container.style.top = y + "px";
  place();
  Promise.all(["sl-menu", "sl-menu-item", "sl-menu-label", "sl-divider"].map((t) => customElements.whenDefined(t)))
    .then(() => Promise.all([...container.querySelectorAll("sl-menu-item")].map((i) => i.updateComplete)))
    .then(() => requestAnimationFrame(() => { if (!container.hidden) place(); }));
}

let featureChoice = null; // resolves the pending chooseFeature() promise

/** Asks which of the features ([{name, label}]) to use, with a menu at (x, y). Resolves to its name, or null if dismissed. */
function chooseFeature(x, y, title, features) {
  closeContextMenu();
  const container = $("context-menu");
  container.innerHTML = `<sl-menu><sl-menu-label>${escapeHtml(title)}</sl-menu-label>
    ${features.map((f) => menuItem("feature:" + f.name, f.label, { iconName: "tag" })).join("")}</sl-menu>`;
  showMenuAt(container, x, y);
  return new Promise((resolve) => {
    featureChoice = resolve;
    const slMenu = container.querySelector("sl-menu");
    slMenu.addEventListener("sl-select", (e) => {
      const value = e.detail.item.value;
      featureChoice = null;
      closeContextMenu();
      resolve(value.substring("feature:".length));
    });
    customElements.whenDefined("sl-menu").then(() => slMenu.focus?.());
  });
}

function closeContextMenu() {
  const container = $("context-menu");
  container.hidden = true;
  container.innerHTML = "";
  if (featureChoice) {
    const resolve = featureChoice;
    featureChoice = null;
    resolve(null);
  }
}

function runMenuAction(value, keys) {
  if (value.startsWith("child:")) {
    afterCommand(api.createChild(Number(value.substring(6)), false), "Created a child");
  } else if (value.startsWith("paste:")) {
    paste(keys, value.substring(6));
  } else if (value.startsWith("sibling:")) {
    afterCommand(api.createChild(Number(value.substring(8)), true), "Created a sibling");
  } else {
    ({ undo, redo, cut: () => cut(keys), copy: () => copy(keys), paste: () => paste(keys), delete: () => remove(keys),
      link: () => copyLink(keys[0]) })[value]?.();
  }
}

document.addEventListener("mousedown", (e) => {
  const container = $("context-menu");
  if (!container.hidden && !e.composedPath().includes(container)) closeContextMenu();
});
document.addEventListener("keydown", (e) => {
  if (e.key === "Escape" && !$("context-menu").hidden) closeContextMenu();
}, true);
window.addEventListener("blur", closeContextMenu);
window.addEventListener("resize", closeContextMenu);

// ------------------------------------------------------------------ properties view

function showProperties(key) {
  propertiesKey = key;
  const container = $("properties");
  if (!key) {
    container.innerHTML = `<div class="properties-empty">Select an object to see its properties.</div>`;
    return;
  }
  const props = api.properties(key);
  const filter = $("property-filter").value.trim().toLowerCase();
  const rows = props.rows.filter((r) => !filter || r.name.toLowerCase().includes(filter));
  const header = `<div class="properties-title">${iconHtml(props.icon)}<span>${escapeHtml(props.title)}</span></div>`;
  if (!props.rows.length) {
    container.innerHTML = header + `<div class="properties-empty">This object has no properties.</div>`;
    return;
  }
  // Group by category, as EMF's property sheet does when categories are given
  const groups = new Map();
  for (const row of rows) {
    const category = row.category || "";
    if (!groups.has(category)) groups.set(category, []);
    groups.get(category).push(row);
  }
  const table = document.createElement("table");
  table.className = "property-table";
  table.innerHTML = `<colgroup><col class="name-col"><col></colgroup>`;
  const tbody = document.createElement("tbody");
  table.append(tbody);
  const categories = [...groups.keys()].sort((a, b) => (a === "" ? -1 : b === "" ? 1 : a.localeCompare(b)));
  for (const category of categories) {
    if (category && groups.size > 1) {
      const tr = document.createElement("tr");
      tr.innerHTML = `<th class="category" colspan="2">${escapeHtml(category)}</th>`;
      tbody.append(tr);
    }
    for (const row of groups.get(category)) tbody.append(propertyRow(key, row));
  }
  container.innerHTML = header;
  container.append(table);
  if (!rows.length) {
    container.insertAdjacentHTML("beforeend", `<div class="properties-empty">No properties match “${escapeHtml(filter)}”.</div>`);
  }
}

function propertyRow(key, row) {
  const tr = document.createElement("tr");
  const name = document.createElement("td");
  name.className = "property-name";
  name.textContent = row.name;
  name.title = row.description ? `${row.name}: ${row.description}` : row.name;
  const cell = document.createElement("td");
  const editor = document.createElement("div");
  editor.className = "property-editor";
  editor.append(propertyEditor(key, row));
  if (row.editable) {
    const reset = Object.assign(document.createElement("sl-icon-button"), {
      name: "arrow-return-left", label: "Restore default value", className: "reset",
    });
    reset.title = "Restore Default Value";
    reset.addEventListener("click", () => afterCommand(api.reset(key, row.id), "Restored the default value"));
    editor.append(reset);
  }
  cell.append(editor);
  tr.append(name, cell);
  return tr;
}

function propertyEditor(key, row) {
  switch (row.kind) {
    case "text": {
      const input = document.createElement(row.multiLine ? "sl-textarea" : "sl-input");
      input.size = "small";
      input.value = row.value;
      if (row.multiLine) input.rows = 3;
      input.setAttribute("autocomplete", "off");
      const commit = () => {
        if (input.value === row.value) return;
        const result = api.setText(key, row.id, input.value);
        if (result.ok) {
          input.classList.remove("invalid");
          afterCommand(result, `Set ${row.name}`);
        } else {
          input.classList.add("invalid");
          error(result.error);
        }
      };
      input.addEventListener("sl-change", commit);
      input.addEventListener("keydown", (e) => {
        if (e.key === "Escape") {
          input.value = row.value;
          input.classList.remove("invalid");
        }
      });
      return input;
    }
    case "boolean": {
      const box = document.createElement("sl-checkbox");
      box.size = "small";
      box.checked = row.value;
      box.textContent = row.value ? "true" : "false";
      box.addEventListener("sl-change", () => afterCommand(api.setBoolean(key, row.id, box.checked), `Set ${row.name}`));
      return box;
    }
    case "choice": {
      const select = document.createElement("sl-select");
      select.size = "small";
      select.hoist = true;
      select.placeholder = "(none)";
      const options = row.choices.map((c, i) => ({ ...c, i }));
      const hasNull = row.choices.some((c, i) => c.label === "" && !c.icon);
      select.innerHTML = options
        .filter((c) => !(c.label === "" && !c.icon))
        .map((c) => `<sl-option value="c${c.i}">${c.icon ? `<span slot="prefix">${iconHtml(c.icon)}</span>` : ""}${escapeHtml(c.label)}</sl-option>`)
        .join("");
      if (hasNull) select.clearable = true;
      select.value = row.selected >= 0 ? `c${row.selected}` : "";
      select.addEventListener("sl-change", () => {
        const value = select.value;
        const index = value ? Number(value.substring(1)) : -1;
        if (index === row.selected) return;
        afterCommand(api.setChoice(key, row.id, index), `Set ${row.name}`);
      });
      return select;
    }
    case "list": {
      const box = document.createElement("div");
      box.className = "property-list";
      const text = document.createElement("span");
      text.className = "property-list-text" + (row.items.length ? "" : " empty");
      text.textContent = row.items.length ? row.items.map((i) => i.label).join(", ") : "(empty)";
      text.title = text.textContent;
      const edit = Object.assign(document.createElement("sl-icon-button"), { name: "three-dots", label: "Edit" });
      edit.title = "Edit " + row.name;
      edit.addEventListener("click", () => openListEditor(key, row));
      text.addEventListener("dblclick", () => openListEditor(key, row));
      box.append(text, edit);
      return box;
    }
    default: {
      const span = document.createElement("div");
      span.className = "property-readonly";
      span.textContent = row.display;
      span.title = row.display;
      return span;
    }
  }
}

// ------------------------------------------------------------------ list editor (EMF's FeatureEditorDialog)

let listEdit = null; // {key, row, items: [{label, value}]}

function openListEditor(key, row) {
  const withChoices = !!row.choices;
  const items = withChoices
    ? row.selected.map((i) => ({ label: row.choices[i]?.label ?? "", value: String(i) }))
    : row.values.map((v, i) => ({ label: row.items[i].label, value: v }));
  listEdit = { key, row, items, withChoices };
  const dialog = $("list-dialog");
  dialog.label = row.name;
  $("list-choices").hidden = !withChoices;
  $("list-filter").hidden = !withChoices;
  $("list-value-entry").hidden = withChoices;
  document.querySelector("#list-source .list-column-title").textContent = withChoices ? "Choices" : "Value";
  $("list-filter").value = "";
  $("list-value").value = "";
  renderListChoices();
  renderListItems();
  dialog.show();
}

function renderListChoices() {
  if (!listEdit.withChoices) return;
  const filter = $("list-filter").value.trim().toLowerCase();
  const used = new Set(listEdit.items.map((i) => i.value));
  $("list-choices").innerHTML = listEdit.row.choices
    .map((c, i) => ({ ...c, i }))
    .filter((c) => c.label !== "" || c.icon)
    .filter((c) => !listEdit.row.unique || !used.has(String(c.i)))
    .filter((c) => !filter || c.label.toLowerCase().includes(filter))
    .map((c) => `<option value="${c.i}">${escapeHtml(c.label)}</option>`)
    .join("");
}

function renderListItems(selected = []) {
  $("list-items").innerHTML = listEdit.items
    .map((item, i) => `<option value="${i}"${selected.includes(i) ? " selected" : ""}>${escapeHtml(item.label)}</option>`)
    .join("");
}

function listAdd() {
  if (listEdit.withChoices) {
    const chosen = [...$("list-choices").selectedOptions].map((o) => Number(o.value));
    for (const i of chosen) listEdit.items.push({ label: listEdit.row.choices[i].label, value: String(i) });
    renderListChoices();
    renderListItems();
  } else {
    const input = $("list-value");
    const value = input.value;
    if (value === "" ) return;
    if (listEdit.row.unique && listEdit.items.some((i) => i.value === value)) {
      error(`'${value}' is already in the list.`);
      return;
    }
    listEdit.items.push({ label: value, value });
    input.value = "";
    renderListItems([listEdit.items.length - 1]);
    input.focus();
  }
}

function listRemove() {
  const chosen = new Set([...$("list-items").selectedOptions].map((o) => Number(o.value)));
  listEdit.items = listEdit.items.filter((_, i) => !chosen.has(i));
  renderListChoices();
  renderListItems();
}

function listMove(delta) {
  const chosen = [...$("list-items").selectedOptions].map((o) => Number(o.value)).sort((a, b) => a - b);
  if (!chosen.length) return;
  const items = listEdit.items;
  if (delta < 0 && chosen[0] === 0) return;
  if (delta > 0 && chosen[chosen.length - 1] === items.length - 1) return;
  const order = delta < 0 ? chosen : [...chosen].reverse();
  for (const i of order) [items[i], items[i + delta]] = [items[i + delta], items[i]];
  renderListItems(chosen.map((i) => i + delta));
}

function setupListEditor() {
  $("list-add").addEventListener("click", listAdd);
  $("list-remove").addEventListener("click", listRemove);
  $("list-up").addEventListener("click", () => listMove(-1));
  $("list-down").addEventListener("click", () => listMove(1));
  $("list-choices").addEventListener("dblclick", listAdd);
  $("list-items").addEventListener("dblclick", listRemove);
  $("list-filter").addEventListener("sl-input", renderListChoices);
  $("list-value").addEventListener("keydown", (e) => {
    if (e.key === "Enter") {
      e.preventDefault();
      listAdd();
    }
  });
  $("list-cancel").addEventListener("click", () => $("list-dialog").hide());
  $("list-ok").addEventListener("click", () => {
    const { key, row, items } = listEdit;
    const result = api.setList(key, row.id, items.map((i) => i.value));
    if (!result.ok) {
      error(result.error);
      return;
    }
    $("list-dialog").hide();
    afterCommand(result, `Set ${row.name}`);
  });
}

// ------------------------------------------------------------------ toolbar, theme, page

function setupToolbar() {
  $("undo-button").addEventListener("click", undo);
  $("redo-button").addEventListener("click", redo);
  $("save-button").addEventListener("click", save);
  $("open-button").addEventListener("click", showOpenPage);
  $("welcome-cancel").addEventListener("click", cancelOpen);
  document.addEventListener("keydown", (e) => {
    if (e.key === "Escape" && !$("welcome").hidden && info && !document.querySelector("sl-dialog[open]")) cancelOpen();
  });
  $("expand-all").addEventListener("click", () => tree && tree.expandAll(true, { depth: 6, loadLazy: true }));
  $("collapse-all").addEventListener("click", () => tree && tree.expandAll(false));
  $("toggle-features").addEventListener("click", () => {
    showFeatures = !showFeatures;
    localStorage.setItem("emf-editor-show-features", String(showFeatures));
    updateFeatureToggle();
    tree?.visit((n) => { n.update(); });
  });
  updateFeatureToggle();
  $("toggle-types").addEventListener("click", () => {
    localStorage.setItem(typesKey(), String(!showTypes()));
    updateTypeToggle();
    tree?.visit((n) => { if (n.data.emfType) n.setTitle(nodeTitle(n.data)); });
  });
  $("property-filter").addEventListener("sl-input", () => showProperties(propertiesKey));
  $("problems-close").addEventListener("click", () => $("problems-dialog").hide());
  $("save-cancel").addEventListener("click", () => $("save-dialog").hide());
  setupListEditor();
}

function setupTheme() {
  const stored = localStorage.getItem("emf-editor-theme");
  const dark = stored ? stored === "dark" : matchMedia("(prefers-color-scheme: dark)").matches;
  applyTheme(dark);
  $("theme-button").addEventListener("click", () => {
    const nowDark = !document.documentElement.classList.contains("sl-theme-dark");
    localStorage.setItem("emf-editor-theme", nowDark ? "dark" : "light");
    applyTheme(nowDark);
  });
}

function applyTheme(dark) {
  document.documentElement.classList.toggle("sl-theme-dark", dark);
  document.documentElement.classList.toggle("sl-theme-light", !dark);
  $("theme-button").name = dark ? "sun" : "moon";
}

window.addEventListener("beforeunload", (e) => {
  if (window.editorDirty) {
    e.preventDefault();
    e.returnValue = "";
  }
});

// Start once the Shoelace components used by script are defined
Promise.all(["sl-dialog", "sl-button", "sl-split-panel", "sl-tooltip", "sl-select", "sl-option", "sl-input",
  "sl-textarea", "sl-checkbox", "sl-menu", "sl-menu-item", "sl-menu-label", "sl-divider", "sl-alert", "sl-icon-button"]
  .map((tag) => customElements.whenDefined(tag))).then(start);
