/*
 * The functions that TeaVM exports from emfeditor.Main (teavm/classes.js), with typed results.
 * They take and return JSON strings; lists of keys are passed as JSON arrays.
 */
import type {
  AddFilesResult, CommandResult, EditorState, FeatureOption, LocateResult, MenuInfo, NodeJson, OpenResult, Properties,
  SaveResult, SourceFile, Where, XmiResult,
} from "./types";

declare global {
  function emfOpen(metamodels: string, models: string): string;
  function emfNew(metamodels: string): string;
  function emfAddNew(): string;
  function emfAddFiles(metamodels: string, models: string): string;
  function emfChildren(key: string): string;
  function emfProperties(key: string): string;
  function emfMenu(keys: string): string;
  function emfState(): string;
  function emfCreateChild(index: number, sibling: boolean): string;
  function emfDelete(keys: string): string;
  function emfCut(keys: string): string;
  function emfCopy(keys: string): string;
  function emfPaste(key: string, feature: string): string;
  function emfDropFeatures(target: string, keys: string): string;
  function emfUndo(): string;
  function emfRedo(): string;
  function emfCanDrop(target: string, where: Where, copy: boolean, keys: string): boolean;
  function emfDrop(target: string, where: Where, copy: boolean, keys: string, feature: string): string;
  function emfSetText(key: string, id: number, text: string): string;
  function emfSetBoolean(key: string, id: number, value: boolean): string;
  function emfSetChoice(key: string, id: number, index: number): string;
  function emfSetList(key: string, id: number, items: string): string;
  function emfReset(key: string, id: number): string;
  function emfSave(): string;
  function emfXmi(key: string): string;
  function emfMetamodelRoots(): string;
  function emfSetShowInherited(show: boolean): string;
  function emfTypePath(key: string): string;
  function emfFragment(key: string): string;
  function emfLocate(fragment: string): string;
}

/** Whether teavm/classes.js was loaded. */
export function javaLoaded(): boolean {
  return typeof (globalThis as { emfOpen?: unknown }).emfOpen === "function";
}

const keysJson = (keys: string[]) => JSON.stringify(keys);

/** Files as Java takes them: a JSON array of [name, uri, text, name, uri, text, ...]. */
const filesJson = (files: SourceFile[]) => JSON.stringify(files.flatMap((f) => [f.name, f.uri, f.text]));

export const api = {
  /** Models and their metamodels, or the metamodels alone (no models) to edit them. */
  open: (metamodels: SourceFile[], models: SourceFile[]): OpenResult =>
    JSON.parse(emfOpen(filesJson(metamodels), filesJson(models))),
  /** A new metamodel when there are no metamodels, otherwise a new model conforming to them. */
  create: (metamodels: SourceFile[]): OpenResult => JSON.parse(emfNew(filesJson(metamodels))),
  /** Adds a new model (or metamodel, when editing metamodels) as an undoable command. */
  addNew: (): CommandResult => JSON.parse(emfAddNew()),
  addFiles: (metamodels: SourceFile[], models: SourceFile[]): AddFilesResult =>
    JSON.parse(emfAddFiles(filesJson(metamodels), filesJson(models))),
  children: (key: string): NodeJson[] => JSON.parse(emfChildren(key)),
  properties: (key: string): Properties => JSON.parse(emfProperties(key)),
  menu: (keys: string[]): MenuInfo => JSON.parse(emfMenu(keysJson(keys))),
  state: (): EditorState => JSON.parse(emfState()),
  createChild: (index: number, sibling: boolean): CommandResult => JSON.parse(emfCreateChild(index, sibling)),
  delete: (keys: string[]): CommandResult => JSON.parse(emfDelete(keysJson(keys))),
  cut: (keys: string[]): CommandResult => JSON.parse(emfCut(keysJson(keys))),
  copy: (keys: string[]): CommandResult => JSON.parse(emfCopy(keysJson(keys))),
  paste: (key: string, feature: string | null): CommandResult => JSON.parse(emfPaste(key, feature ?? "")),
  dropFeatures: (target: string, keys: string[]): FeatureOption[] =>
    (JSON.parse(emfDropFeatures(target, keysJson(keys))) as { features?: FeatureOption[] }).features ?? [],
  undo: (): CommandResult => JSON.parse(emfUndo()),
  redo: (): CommandResult => JSON.parse(emfRedo()),
  canDrop: (target: string, where: Where, copy: boolean, keys: string[]): boolean =>
    emfCanDrop(target, where, copy, keysJson(keys)),
  drop: (target: string, where: Where, copy: boolean, keys: string[], feature: string | null): CommandResult =>
    JSON.parse(emfDrop(target, where, copy, keysJson(keys), feature ?? "")),
  setText: (key: string, id: number, text: string): CommandResult => JSON.parse(emfSetText(key, id, text)),
  setBoolean: (key: string, id: number, value: boolean): CommandResult => JSON.parse(emfSetBoolean(key, id, value)),
  setChoice: (key: string, id: number, index: number): CommandResult => JSON.parse(emfSetChoice(key, id, index)),
  setList: (key: string, id: number, items: string[]): CommandResult =>
    JSON.parse(emfSetList(key, id, JSON.stringify(items))),
  reset: (key: string, id: number): CommandResult => JSON.parse(emfReset(key, id)),
  save: (): SaveResult => JSON.parse(emfSave()),
  /** The XMI of a resource, or of an element's resource with the element's lines. Changes nothing. */
  xmi: (key: string): XmiResult => JSON.parse(emfXmi(key)),
  /** The metamodels shown, read-only, beside the models; none when editing metamodels. */
  metamodelRoots: (): NodeJson[] => JSON.parse(emfMetamodelRoots()),
  /** Shows or hides the features that classes inherit, after their own children in the tree. */
  setShowInherited: (show: boolean): void => { emfSetShowInherited(show); },
  /** The keys from a metamodel resource down to a model element's class. */
  typePath: (key: string): { ok: boolean; error?: string; path?: string[] } => JSON.parse(emfTypePath(key)),
  /** The element's URI fragment, or null if it has none (e.g. the resource). */
  fragment: (key: string): string | null => (JSON.parse(emfFragment(key)) as { fragment?: string | null }).fragment ?? null,
  locate: (fragment: string): LocateResult => JSON.parse(emfLocate(fragment)),
};
