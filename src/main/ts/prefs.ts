/** The user's display preferences, kept in localStorage. */
import { editor } from "./state";

const FEATURES_KEY = "emf-editor-show-features";
const INHERITED_KEY = "emf-editor-show-inherited";
const SORTED_KEY = "emf-editor-sort-metamodels";
const THEME_KEY = "emf-editor-theme";
const typesKey = () => "emf-editor-show-types-" + (editor.info?.mode ?? "model");

/** Whether the tree shows element types. Per mode, defaulting to EMF's editors: types in models, not in metamodels. */
export function showTypes(): boolean {
  const stored = localStorage.getItem(typesKey());
  return stored == null ? editor.info?.mode !== "metamodel" : stored === "true";
}

export function setShowTypes(on: boolean): void {
  localStorage.setItem(typesKey(), String(on));
}

/** Whether the tree shows each element's containing feature: off unless turned on. */
export function showFeatures(): boolean {
  return localStorage.getItem(FEATURES_KEY) === "true";
}

export function setShowFeatures(on: boolean): void {
  localStorage.setItem(FEATURES_KEY, String(on));
}

/** Whether classes show the features they inherit: off unless turned on. */
export function showInherited(): boolean {
  return localStorage.getItem(INHERITED_KEY) === "true";
}

export function setShowInherited(on: boolean): void {
  localStorage.setItem(INHERITED_KEY, String(on));
}

/** Whether the metamodels panel lists classifiers and features alphabetically: off unless turned on. */
export function sortMetamodels(): boolean {
  return localStorage.getItem(SORTED_KEY) === "true";
}

export function setSortMetamodels(on: boolean): void {
  localStorage.setItem(SORTED_KEY, String(on));
}

/** Whether to use the dark theme: as stored, or else as the system prefers. */
export function darkTheme(): boolean {
  const stored = localStorage.getItem(THEME_KEY);
  return stored ? stored === "dark" : matchMedia("(prefers-color-scheme: dark)").matches;
}

export function setDarkTheme(dark: boolean): void {
  localStorage.setItem(THEME_KEY, dark ? "dark" : "light");
}
