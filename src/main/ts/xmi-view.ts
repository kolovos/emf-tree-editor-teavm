/**
 * The XMI view: a closable panel under the properties that shows the XMI of a resource as it would be saved.
 * For an element it shows the element's resource, with the element's lines highlighted. While it is open it follows
 * the selection, and it is updated whenever the properties are, which includes after every change to the model.
 */
import { api } from "./api/java";
import type { XmiResult } from "./api/types";
import { download } from "./save";
import { highlightXml } from "./util/xml-highlight";
import { editor } from "./state";
import { $, escapeHtml } from "./util/dom";
import { closeSplit, isSplitOpen, openSplit } from "./util/split";
import { showProblems, toast } from "./util/notify";

/** The key whose XMI is shown, and what was last shown (to avoid redrawing the same text). */
let shownKey: string | null = null;
let shown: XmiResult | null = null;

export function isXmiOpen(): boolean {
  return isSplitOpen("side-split");
}

/** Opens the view on a resource or element, scrolling the element into view. */
export function viewXmi(key: string): void {
  openSplit("side-split", 55);
  show(key, true);
}

export function closeXmi(): void {
  closeSplit("side-split");
  shownKey = null;
  shown = null;
}

/**
 * Updates the open view after the selection or the model changed: shows the XMI of key (the selected object), or
 * of what it showed before when nothing is selected.
 */
export function refreshXmi(key: string | null): void {
  if (!isXmiOpen()) return;
  const target = key ?? shownKey;
  if (target) show(target, target !== shownKey);
}

/** Shows the XMI again from the model, in case the view missed a change. */
export function reloadXmi(): void {
  const key = editor.propertiesKey ?? shownKey;
  if (!isXmiOpen() || !key) return;
  show(key, false, true);
}

/** Shows the XMI for key; reveal scrolls to the element, force redraws even if nothing seems to have changed. */
function show(key: string, reveal: boolean, force = false): void {
  const result = api.xmi(key);
  const code = $("xmi-code");
  shownKey = key;
  if (!result.ok) {
    shown = null;
    $("xmi-name").textContent = "";
    $("xmi-uri").textContent = "";
    code.innerHTML = `<div class="xmi-message">${escapeHtml(result.error ?? "The XMI could not be shown.")}</div>`;
    return;
  }
  const sameText = shown && shown.uri === result.uri && shown.content === result.content;
  if (sameText && shown!.firstLine === result.firstLine && shown!.lastLine === result.lastLine && !reveal && !force) return;
  const sameResource = shown?.uri === result.uri;
  shown = result;
  $("xmi-name").textContent = result.name;
  $("xmi-uri").textContent = result.uri;
  $("xmi-uri").title = result.uri;
  const highlighted = (n: number) => result.firstLine > 0 && n >= result.firstLine && n <= result.lastLine;
  const lines = highlightXml(result.content.replace(/\n$/, ""));
  // Keep the scroll position while the same resource is shown, e.g. after an edit
  const scrollTop = sameResource ? code.scrollTop : 0;
  const scrollLeft = sameResource ? code.scrollLeft : 0;
  code.innerHTML = lines
    .map((line, i) => `<span class="xmi-line${highlighted(i + 1) ? " highlighted" : ""}">${line || " "}</span>`)
    .join("");
  code.scrollTop = scrollTop;
  code.scrollLeft = scrollLeft;
  revealHighlight(reveal || !sameResource);
}

/** Scrolls the highlighted lines into view: always if asked to, otherwise only if none of them is visible. */
function revealHighlight(always: boolean): void {
  const code = $("xmi-code");
  const first = code.querySelector<HTMLElement>(".xmi-line.highlighted");
  if (!first) return;
  const all = code.querySelectorAll<HTMLElement>(".xmi-line.highlighted");
  const last = all[all.length - 1];
  const box = code.getBoundingClientRect();
  const top = first.getBoundingClientRect().top - box.top + code.scrollTop;
  const bottom = last.getBoundingClientRect().bottom - box.top + code.scrollTop;
  const visible = bottom > code.scrollTop && top < code.scrollTop + code.clientHeight;
  if (always || !visible) code.scrollTop = Math.max(0, top - 3 * first.offsetHeight);
}

export function setupXmiView(): void {
  $("xmi-close").addEventListener("click", closeXmi);
  $("xmi-refresh").addEventListener("click", reloadXmi);
  $("xmi-copy").addEventListener("click", async () => {
    if (!shown) return;
    try {
      await navigator.clipboard.writeText(shown.content);
      toast("XMI copied", "success", "copy");
    } catch {
      showProblems("The XMI could not be copied to the clipboard.", []);
    }
  });
  $("xmi-download").addEventListener("click", () => {
    if (shown) download({ name: shown.name, content: shown.content, type: "application/xml" });
  });
}
