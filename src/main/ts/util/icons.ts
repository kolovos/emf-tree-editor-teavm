/*
 * Icons come from the Java side as image paths. EMF's reflective editor shows a generic item icon tinted per class;
 * such paths end with "/Item.gif#<class>".
 */
import { escapeHtml } from "./dom";

/** A hue for a class name, as EMF tints the reflective editor's generic item icon per class. */
function hueOf(name: string): number {
  let hash = 0;
  for (const c of name) hash = (hash * 31 + c.charCodeAt(0)) | 0;
  return Math.abs(hash) % 360;
}

/** The CSS filter for an icon path: a hue for EMF's generic Item.gif, nothing for other images. */
function tintFilter(icon: string): [path: string, filter: string] {
  const [path, fragment] = icon.split("#");
  return [path, path.endsWith("/Item.gif") && fragment ? `filter: hue-rotate(${hueOf(fragment)}deg) saturate(1.6);` : ""];
}

/** An <img> (HTML) for an icon path from the API; "Item.gif#Book" is tinted for class Book. */
export function iconHtml(icon: string | null | undefined, cls = "choice-icon"): string {
  if (!icon) return "";
  const [path, filter] = tintFilter(icon);
  const style = filter ? ` style="${filter.slice(0, -1)}"` : "";
  return `<img class="${cls}" src="${escapeHtml(path)}" alt=""${style}>`;
}

/** Wunderbaum's icon option for an icon path: HTML so that a class tint can be applied. */
export function treeIcon(icon: string | null | undefined): string | false {
  if (!icon) return false;
  const [path, filter] = tintFilter(icon);
  return `<i class="wb-icon" style="background-image: url('${escapeHtml(path)}');${filter}"></i>`;
}
