/**
 * Split panels whose second part can be closed (the XMI view, the metamodels): closed, the first part takes the
 * whole space. Each one's size is kept while it is closed.
 */
import type { SlSplitPanel } from "@shoelace-style/shoelace";
import { $ } from "./dom";

/** The position of each split panel while open, in percent. */
const positions = new Map<string, number>();

export function isSplitOpen(id: string): boolean {
  return !$(id).classList.contains("split-closed");
}

/** Opens the second part, at its earlier size or else at defaultPosition (the first part's percentage). */
export function openSplit(id: string, defaultPosition: number): void {
  if (isSplitOpen(id)) return;
  const panel = $<SlSplitPanel>(id);
  panel.classList.remove("split-closed");
  panel.disabled = false;
  panel.position = positions.get(id) ?? defaultPosition;
}

export function closeSplit(id: string): void {
  if (!isSplitOpen(id)) return;
  const panel = $<SlSplitPanel>(id);
  positions.set(id, panel.position);
  panel.classList.add("split-closed");
  panel.disabled = true;
  panel.position = 100;
}
