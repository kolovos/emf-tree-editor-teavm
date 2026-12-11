/*
 * The popup menu container (#context-menu), shared by the context menu and the feature chooser. Only one menu is
 * shown at a time; it closes on a click elsewhere, Escape, and when the window loses focus or is resized.
 */
import type { SlMenu, SlMenuItem, SlSelectEvent } from "@shoelace-style/shoelace";
import { $, escapeHtml, whenDefined } from "../util/dom";
import { iconHtml } from "../util/icons";

const container = () => $("context-menu");

/** Called when the open menu is closed without a choice. */
let onClose: (() => void) | null = null;

export interface MenuItemOptions {
  /** An image path from the API. */
  icon?: string | null;
  /** A Bootstrap icon name. */
  iconName?: string;
  disabled?: boolean;
  shortcutText?: string;
}

/** The HTML for an sl-menu-item that is chosen by its value. */
export function menuItem(value: string, label: string, { icon, iconName, disabled = false, shortcutText }: MenuItemOptions = {}): string {
  const prefix = icon ? `<span slot="prefix">${iconHtml(icon)}</span>`
    : iconName ? `<sl-icon slot="prefix" name="${iconName}"></sl-icon>` : "";
  const suffix = shortcutText ? `<span slot="suffix" class="shortcut">${escapeHtml(shortcutText)}</span>` : "";
  return `<sl-menu-item value="${escapeHtml(value)}"${disabled ? " disabled" : ""}>${prefix}${escapeHtml(label)}${suffix}</sl-menu-item>`;
}

/**
 * Shows a menu (the HTML of an sl-menu) at (x, y), kept on screen. Calls choose with the value of the item chosen,
 * after closing the menu, or else dismissed when the menu is closed without a choice.
 */
export function showMenu(html: string, x: number, y: number, choose: (value: string) => void, dismissed?: () => void): void {
  closeMenu();
  const element = container();
  element.innerHTML = html;
  place(element, x, y);
  const menu = element.querySelector<SlMenu>("sl-menu")!;
  onClose = dismissed ?? null;
  menu.addEventListener("sl-select", (e) => {
    const value = ((e as SlSelectEvent).detail.item as SlMenuItem).value;
    if (!value) return; // an item that opens a submenu
    onClose = null; // chosen, not dismissed
    closeMenu();
    choose(value);
  });
  whenDefined("sl-menu").then(() => menu.focus());
}

/** Shows the container at (x, y), kept on screen. */
function place(element: HTMLElement, x: number, y: number): void {
  element.hidden = false;
  // Its size is only known once Shoelace has rendered the items, so place it again then
  const move = () => {
    const rect = element.getBoundingClientRect();
    element.style.left = Math.max(4, Math.min(x, window.innerWidth - rect.width - 8)) + "px";
    element.style.top = Math.max(4, Math.min(y, window.innerHeight - rect.height - 8)) + "px";
  };
  element.style.left = x + "px";
  element.style.top = y + "px";
  move();
  whenDefined("sl-menu", "sl-menu-item", "sl-menu-label", "sl-divider")
    .then(() => Promise.all([...element.querySelectorAll<SlMenuItem>("sl-menu-item")].map((i) => i.updateComplete)))
    .then(() => requestAnimationFrame(() => { if (!element.hidden) move(); }));
}

export function closeMenu(): void {
  const element = container();
  element.hidden = true;
  element.innerHTML = "";
  const closed = onClose;
  onClose = null;
  closed?.();
}

export function isMenuOpen(): boolean {
  return !container().hidden;
}

/** Closes the menu on a click elsewhere, Escape, and when the window loses focus or is resized. */
export function setupPopupMenu(): void {
  document.addEventListener("mousedown", (e) => {
    if (isMenuOpen() && !e.composedPath().includes(container())) closeMenu();
  });
  document.addEventListener("keydown", (e) => {
    if (e.key === "Escape" && isMenuOpen()) closeMenu();
  }, true);
  window.addEventListener("blur", closeMenu);
  window.addEventListener("resize", closeMenu);
}
