/** Keyboard shortcuts: in the tree, and anywhere on the page outside text fields and dialogs. */
import { copy, cut, paste, redo, remove, undo } from "./commands";
import { openContextMenu } from "./menu/context-menu";
import { save } from "./save";
import { editor } from "./state";
import { $, isMac, isModKey } from "./util/dom";

type Action = () => void;

/** The action for a key, or null. */
function shortcut(e: KeyboardEvent): Action | null {
  const mod = isModKey(e);
  const key = e.key.toLowerCase();
  if (mod && key === "s") return save;
  if (mod && key === "z" && !e.shiftKey) return undo;
  if (mod && ((key === "z" && e.shiftKey) || key === "y")) return redo;
  if (mod && key === "x") return () => cut();
  if (mod && key === "c") return () => copy();
  if (mod && key === "v") return () => paste();
  if (key === "delete" || (isMac && key === "backspace")) return () => remove();
  if (key === "contextmenu" || (e.shiftKey && key === "f10")) return openMenuAtActiveRow;
  return null;
}

function openMenuAtActiveRow(): void {
  const row = editor.tree?.getActiveNode() && document.querySelector("#tree .wb-row.wb-active");
  const rect = row ? row.getBoundingClientRect() : { left: 100, bottom: 100 };
  openContextMenu(rect.left + 40, rect.bottom);
}

/** Wunderbaum's keydown handler: returns false for keys it handled. */
export function onTreeKey(e: KeyboardEvent): false | void {
  const action = shortcut(e);
  if (action) {
    e.preventDefault();
    action();
    return false;
  }
}

/** Shortcuts while the focus is outside the tree (the tree's own are handled by onTreeKey). */
export function setupKeyboard(): void {
  document.addEventListener("keydown", (e) => {
    if (!editor.info || !editor.tree) return;
    // Leave editing keys to text fields and dialogs
    const target = e.composedPath()[0] as HTMLElement | undefined;
    if (target && (target.closest?.("sl-dialog") || ["INPUT", "TEXTAREA", "SELECT"].includes(target.tagName))) {
      if (isModKey(e) && e.key.toLowerCase() === "s") {
        e.preventDefault();
        save();
      }
      return;
    }
    if ($("tree").contains(document.activeElement)) return;
    const action = shortcut(e);
    // In the metamodels, which cannot be changed, only saving and undoing apply (to the models)
    if (action && $("metamodel-tree").contains(document.activeElement) && ![save, undo, redo].includes(action)) return;
    if (action && !(e.key === "Backspace" || e.key === "Delete")) {
      e.preventDefault();
      action();
    }
  });
}
