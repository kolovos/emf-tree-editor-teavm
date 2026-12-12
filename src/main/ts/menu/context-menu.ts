/** The tree's context menu: New Child/Sibling, undo/redo, clipboard, Delete, Go to Type, View XMI and Copy Link, as in EMF's editors. */
import type { WunderbaumNode } from "wb_node";
import { api } from "../api/java";
import type { ChildAction } from "../api/types";
import { copy, createChild, cut, paste, redo, remove, undo } from "../commands";
import { copyLink, elementLink } from "../links";
import { showProperties } from "../properties/view";
import { editor } from "../state";
import { clearSelection, selectedKeys } from "../tree/selection";
import { escapeHtml, isMac, MOD, REDO_SHORTCUT } from "../util/dom";
import { iconHtml } from "../util/icons";
import { menuItem, showMenu } from "./popup";
import { viewXmi } from "../xmi-view";
import { goToType } from "../metamodels";

/** Opens the menu for the row that was right-clicked, selecting it unless it is part of the selection. */
export function onContextMenu(e: MouseEvent): void {
  const node = mar10.Wunderbaum.getNode(e);
  if (!node) return;
  e.preventDefault();
  if (!node.isSelected()) selectOnly(node);
  openContextMenu(e.clientX, e.clientY);
}

function selectOnly(node: WunderbaumNode): void {
  clearSelection();
  node.setSelected(true);
  node.setActive(true, { noEvents: true });
  showProperties(node.key);
  editor.anchorKey = node.key;
}

/** Opens the context menu for the selection at (x, y). */
export function openContextMenu(x: number, y: number): void {
  const keys = selectedKeys();
  const menu = api.menu(keys);
  const state = menu.state;
  const link = keys.length === 1 ? elementLink(keys[0]) : null;
  const pasteFeatures = menu.pasteFeatures ?? [];
  const html = `<sl-menu>
    ${submenu("New Child", "plus-square", menu.newChild, "child:")}
    ${submenu("New Sibling", "plus-square-dotted", menu.newSibling, "sibling:")}
    <sl-divider></sl-divider>
    ${menuItem("undo", state.canUndo ? `Undo ${state.undoLabel}` : "Undo", { disabled: !state.canUndo, iconName: "arrow-counterclockwise", shortcutText: MOD + "Z" })}
    ${menuItem("redo", state.canRedo ? `Redo ${state.redoLabel}` : "Redo", { disabled: !state.canRedo, iconName: "arrow-clockwise", shortcutText: REDO_SHORTCUT })}
    <sl-divider></sl-divider>
    ${menuItem("cut", "Cut", { disabled: !menu.canCut, iconName: "scissors", shortcutText: MOD + "X" })}
    ${menuItem("copy", "Copy", { disabled: !menu.canCopy, iconName: "copy", shortcutText: MOD + "C" })}
    ${pasteFeatures.length > 1
      ? `<sl-menu-item><sl-icon slot="prefix" name="clipboard"></sl-icon>Paste Into
          <sl-menu slot="submenu">${pasteFeatures.map((f) => menuItem("paste:" + f.name, f.label)).join("")}</sl-menu></sl-menu-item>`
      : menuItem("paste", "Paste", { disabled: !menu.canPaste, iconName: "clipboard", shortcutText: MOD + "V" })}
    <sl-divider></sl-divider>
    ${menuItem("delete", menu.resources ? "Remove from Editor" : "Delete", { disabled: !menu.canDelete, iconName: menu.resources ? "x-square" : "trash3", shortcutText: isMac ? "⌫" : "Del" })}
    <sl-divider></sl-divider>
    ${editor.info?.mode === "model" ? menuItem("type", "Go to Type", { disabled: !menu.canGoToType, iconName: "box-arrow-in-up-right" }) : ""}
    ${menuItem("xmi", "View XMI", { disabled: !menu.canViewXmi, iconName: "filetype-xml" })}
    ${menuItem("link", "Copy Link", { disabled: !link, iconName: "link-45deg" })}
  </sl-menu>`;
  showMenu(html, x, y, (value) => runAction(value, keys));
}

/** A submenu of New Child or New Sibling actions, chosen as prefix + index. */
function submenu(label: string, iconName: string, actions: ChildAction[], prefix: string): string {
  if (!actions.length) {
    return `<sl-menu-item disabled><sl-icon slot="prefix" name="${iconName}"></sl-icon>${escapeHtml(label)}</sl-menu-item>`;
  }
  // Actions with a group (e.g. EAnnotations for several sources) go in a nested submenu, at the first one's place
  const entries: (string | { group: string; icon: string | null; items: string[] })[] = [];
  const groups = new Map<string, { group: string; icon: string | null; items: string[] }>();
  for (const a of actions) {
    const item = menuItem(prefix + a.index, a.label, { icon: a.icon });
    if (!a.group) {
      entries.push(item);
    } else if (groups.has(a.group)) {
      groups.get(a.group)!.items.push(item);
    } else {
      const group = { group: a.group, icon: a.icon, items: [item] };
      groups.set(a.group, group);
      entries.push(group);
    }
  }
  const html = entries.map((e) => typeof e === "string" ? e
    : `<sl-menu-item><span slot="prefix">${iconHtml(e.icon)}</span>${escapeHtml(e.group)}
        <sl-menu slot="submenu">${e.items.join("")}</sl-menu></sl-menu-item>`);
  return `<sl-menu-item><sl-icon slot="prefix" name="${iconName}"></sl-icon>${escapeHtml(label)}
    <sl-menu slot="submenu">${html.join("")}</sl-menu>
  </sl-menu-item>`;
}

function runAction(value: string, keys: string[]): void {
  const [action, argument] = value.split(/:(.*)/s);
  switch (action) {
    case "child": return createChild(Number(argument), false);
    case "sibling": return createChild(Number(argument), true);
    case "paste": paste(keys, argument ?? null); return;
    case "undo": return undo();
    case "redo": return redo();
    case "cut": return cut(keys);
    case "copy": return copy(keys);
    case "delete": return remove(keys);
    case "link": copyLink(keys[0]); return;
    case "xmi": return viewXmi(keys[0]);
    case "type": goToType(keys[0]); return;
  }
}
