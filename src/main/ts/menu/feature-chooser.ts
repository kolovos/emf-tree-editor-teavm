import type { FeatureOption } from "../api/types";
import { escapeHtml } from "../util/dom";
import { menuItem, showMenu } from "./popup";

/**
 * Asks which of the containment features to use (e.g. to drop or paste into), with a menu at (x, y).
 * Resolves to the feature's name, or null if the menu was dismissed.
 */
export function chooseFeature(x: number, y: number, title: string, features: FeatureOption[]): Promise<string | null> {
  const html = `<sl-menu><sl-menu-label>${escapeHtml(title)}</sl-menu-label>
    ${features.map((f) => menuItem("feature:" + f.name, f.label, { iconName: "tag" })).join("")}</sl-menu>`;
  return new Promise((resolve) => {
    showMenu(html, x, y, (value) => resolve(value.substring("feature:".length)), () => resolve(null));
  });
}
