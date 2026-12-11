/*
 * The functions that TeaVM exports from emfeditor.Main (teavm/classes.js), with typed results.
 * They take and return JSON strings; lists of keys are passed as JSON arrays.
 */
import type {
  CommandResult, EditorState, FeatureOption, LocateResult, MenuInfo, NodeJson, OpenResult, Properties, SaveResult,
  Where,
} from "./types";

declare global {
  function emfOpen(mmName: string, mmText: string, modelName: string, modelText: string): string;
  function emfNew(mmName: string, mmText: string): string;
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
  function emfFragment(key: string): string;
  function emfLocate(fragment: string): string;
}

/** Whether teavm/classes.js was loaded. */
export function javaLoaded(): boolean {
  return typeof (globalThis as { emfOpen?: unknown }).emfOpen === "function";
}

const keysJson = (keys: string[]) => JSON.stringify(keys);

export const api = {
  open: (mmName: string, mmText: string, modelName: string | null, modelText: string | null): OpenResult =>
    JSON.parse(emfOpen(mmName, mmText, modelName ?? "", modelText ?? "")),
  /** A new metamodel when mmText is null, otherwise a new model conforming to the metamodel. */
  create: (mmName: string | null, mmText: string | null): OpenResult => JSON.parse(emfNew(mmName ?? "", mmText ?? "")),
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
  /** The element's URI fragment, or null if it has none (e.g. the resource). */
  fragment: (key: string): string | null => (JSON.parse(emfFragment(key)) as { fragment?: string | null }).fragment ?? null,
  locate: (fragment: string): LocateResult => JSON.parse(emfLocate(fragment)),
};
