/*
 * The JSON that the Java side (emfeditor.Main and emfeditor.core.EditorSession) returns.
 * Keep in step with the Json the Java code writes.
 */

/** A tree item: an object in the resource, or the resource itself. */
export interface NodeJson {
  key: string;
  /** EMF's label, e.g. "Element a", or "a" for an Ecore element. */
  title: string;
  /** An image path; "…/Item.gif#Book" is EMF's generic icon, to be tinted for class Book. */
  icon: string | null;
  /** The type as EMF shows it, e.g. "Element" or "EClass"; absent for the resource. */
  type?: string;
  /** The label without the type; "" when the object has no label of its own. */
  name?: string;
  /** The display name of the containing feature; absent for top-level objects. */
  feature?: string;
  /** Whether the item has children (loaded when it is expanded). */
  lazy?: boolean;
}

export interface EditorState {
  dirty: boolean;
  canUndo: boolean;
  undoLabel: string;
  canRedo: boolean;
  redoLabel: string;
}

export type Mode = "model" | "metamodel";

/** What emfOpen and emfNew return for a document that could be opened. */
export interface OpenInfo {
  mode: Mode;
  fileName: string;
  metamodelName: string;
  warnings: string[];
  root: NodeJson;
  state: EditorState;
}

/** What emfOpen and emfNew return when the files could not be opened. */
export interface OpenFailure {
  error: string;
  problems?: string[];
}

export type OpenResult = OpenInfo | OpenFailure;

/** The result of a command: the paths (keys from the resource down) of the objects to select afterwards. */
export interface CommandResult {
  ok: boolean;
  error?: string;
  select?: string[][];
  state?: EditorState;
}

/** A containment feature that objects can go into. */
export interface FeatureOption {
  name: string;
  label: string;
}

/** A New Child or New Sibling action. */
export interface ChildAction {
  index: number;
  label: string;
  icon: string | null;
  /** The submenu that the action goes in, e.g. "EAnnotation" when there are several annotation sources. */
  group?: string;
}

export interface MenuInfo {
  newChild: ChildAction[];
  newSibling: ChildAction[];
  canCut: boolean;
  canCopy: boolean;
  canPaste: boolean;
  canDelete: boolean;
  /** The features that the clipboard can be pasted into. */
  pasteFeatures?: FeatureOption[];
  state: EditorState;
}

export interface Choice {
  label: string;
  icon: string | null;
}

interface PropertyBase {
  /** The descriptor's index, passed back when the property is changed. */
  id: number;
  name: string;
  category: string | null;
  description: string | null;
  display: string;
  editable: boolean;
}

export interface TextProperty extends PropertyBase {
  kind: "text";
  value: string;
  multiLine: boolean;
}

export interface BooleanProperty extends PropertyBase {
  kind: "boolean";
  value: boolean;
}

export interface ChoiceProperty extends PropertyBase {
  kind: "choice";
  choices: Choice[];
  /** The index of the value in choices, or -1. */
  selected: number;
}

/** A many-valued property: either references or enum values (choices) or data values (values). */
export interface ListProperty extends PropertyBase {
  kind: "list";
  unique: boolean;
  items: { label: string }[];
  choices?: Choice[];
  selected?: number[];
  values?: string[];
}

export interface ReadOnlyProperty extends PropertyBase {
  kind: "readonly";
}

export type PropertyRow = TextProperty | BooleanProperty | ChoiceProperty | ListProperty | ReadOnlyProperty;

export interface Properties {
  title?: string;
  icon?: string | null;
  rows: PropertyRow[];
}

export interface SavedFile {
  name: string;
  content: string;
  type: string;
}

export interface SaveResult {
  ok?: boolean;
  error?: string;
  files: SavedFile[];
  problems?: string[];
  state?: EditorState;
}

export interface LocateResult {
  ok: boolean;
  path?: string[];
  error?: string;
}

/** Where objects are dropped relative to the target. */
export type Where = "before" | "on" | "after";
