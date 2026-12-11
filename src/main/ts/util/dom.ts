/** The element with the id, typed as the caller expects (e.g. $<SlDialog>("save-dialog")). */
export function $<T extends HTMLElement = HTMLElement>(id: string): T {
  const element = document.getElementById(id);
  if (!element) throw new Error(`No element #${id}`);
  return element as T;
}

export const isMac = /Mac|iPhone|iPad/.test(navigator.platform);
/** The prefix for keyboard shortcuts in labels: "⌘" or "Ctrl+". */
export const MOD = isMac ? "⌘" : "Ctrl+";
export const REDO_SHORTCUT = isMac ? "⇧⌘Z" : "Ctrl+Y";

/** Whether the platform's command key (⌘ or Ctrl) is down. */
export function isModKey(e: KeyboardEvent | MouseEvent): boolean {
  return isMac ? e.metaKey : e.ctrlKey;
}

const ENTITIES: Record<string, string> = { "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" };

export function escapeHtml(text: unknown): string {
  return String(text ?? "").replace(/[&<>"']/g, (c) => ENTITIES[c]);
}

/** Resolves once the custom elements are defined (Shoelace's autoloader defines them as they appear). */
export function whenDefined(...tags: string[]): Promise<unknown> {
  return Promise.all(tags.map((tag) => customElements.whenDefined(tag)));
}
