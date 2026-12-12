/*
 * Drag and drop in the tree: objects are moved (or copied, with Alt on macOS / Ctrl elsewhere) before, after or
 * onto other objects. The Java side decides where a drop is allowed and performs it as one undoable command.
 */
import type { DndOptionsType, DropRegionType } from "types";
import { api } from "../api/java";
import type { Where } from "../api/types";
import { afterCommand } from "../commands";
import { chooseFeature } from "../menu/feature-chooser";
import { tree } from "../state";
import { $, isMac } from "../util/dom";
import { emfData, isResource } from "./nodes";
import { selectedKeys } from "./selection";

/** The keys of the objects being dragged. */
let dragKeys: string[] = [];

function isCopyDrag(event: MouseEvent): boolean {
  return isMac ? event.altKey : event.ctrlKey;
}

const whereOf = (region: DropRegionType): Where => (region === "over" ? "on" : region);

/**
 * While nodes are dragged, the tree has the class dragging-nodes (see app.css), which makes drop positions
 * (before/on/after) depend on the row, not on the part of it under the pointer.
 */
function setDragging(on: boolean): void {
  $("tree").classList.toggle("dragging-nodes", on);
}

/** Wunderbaum's dnd options; its types only allow the default auto-expand delay. */
type DndOptions = Omit<DndOptionsType, "autoExpandMS"> & { autoExpandMS: number };

export function dndOptions(): DndOptionsType {
  const options: DndOptions = {
    effectAllowed: "copyMove",
    dropEffectDefault: "move",
    guessDropEffect: true,
    // Wunderbaum judges "void" moves (next to itself, onto its parent) by tree position, which is wrong when an
    // object's neighbours or parent are in another containment feature: dropping there changes its feature.
    // The Java side refuses drops that would change nothing (api.canDrop) instead.
    preventVoidMoves: false,
    preventRecursion: true,
    preventLazyParents: false,
    preventForeignNodes: true,
    serializeClipboardData: false,
    autoExpandMS: 800,
    dragStart: (e) => {
      // Resources stay where they are
      if (isResource(e.node) || emfData(e.node).inheritedFrom) return false;
      const keys = selectedKeys();
      dragKeys = keys.includes(e.node.key) ? keys.filter((k) => !isResource(tree().findKey(k)!) && !emfData(tree().findKey(k)!).inheritedFrom) : [e.node.key];
      e.event.dataTransfer!.effectAllowed = "copyMove";
      // Not during dragstart itself: Chrome cancels a drag whose source changes then
      setTimeout(() => { if (dragKeys.length) setDragging(true); }, 0);
      return true;
    },
    dragEnter: (e) => {
      if (dragKeys.includes(e.node.key)) return false;
      const copy = isCopyDrag(e.event);
      const regions = (["before", "over", "after"] as DropRegionType[])
        .filter((r) => api.canDrop(e.node.key, whereOf(r), copy, dragKeys));
      return regions.length ? regions : false;
    },
    dragOver: (e) => {
      e.event.dataTransfer!.dropEffect = isCopyDrag(e.event) ? "copy" : "move";
    },
    drop: async (e) => {
      setDragging(false);
      // A drop can arrive without a region if the pointer never settled on the target
      if (!e.region || !dragKeys.length) return;
      const copy = e.suggestedDropEffect === "copy" || isCopyDrag(e.event);
      const where = whereOf(e.region);
      const keys = dragKeys;
      const target = e.node.key;
      dragKeys = [];
      let feature: string | null = null;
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
      setDragging(false);
    },
  };
  return options as unknown as DndOptionsType;
}
