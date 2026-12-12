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
  /** A resource's URI; only resources have one. */
  uri?: string;
  /** For a feature that a class inherits (shown when inherited features are), the class that declares it. */
  inheritedFrom?: string;
}

export interface EditorState {
  dirty: boolean;
  canUndo: boolean;
  undoLabel: string;
  canRedo: boolean;
  redoLabel: string;
}

export type Mode = "model" | "metamodel";

/** A file to open, with the URI for its resource ("" for its name). */
export interface SourceFile {
  name: string;
  uri: string;
  text: string;
}

/** What emfOpen and emfNew return for documents that could be opened. */
export interface OpenInfo {
  mode: Mode;
  /** The key of the resource set, whose children (the resources being edited) are the tree's top-level nodes. */
  rootKey: string;
  roots: NodeJson[];
  /** The names of the metamodels. */
  metamodels: string[];
  warnings: string[];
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

/** The result of adding files: a command result, with problems if they could not be opened. */
export interface AddFilesResult extends CommandResult {
  warnings?: string[];
  problems?: string[];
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
  /** Whether the selection is resources, which Delete removes from the editor. */
  resources?: boolean;
  /** The features that the clipboard can be pasted into. */
  pasteFeatures?: FeatureOption[];
  /** Whether the selection is one model element whose class is in the metamodels shown beside the models. */
  canGoToType?: boolean;
  /** Whether the selection is one resource or element, whose XMI can be viewed. */
  canViewXmi?: boolean;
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
  /** The URI of the resource saved. */
  uri: string;
  content: string;
  type: string;
  /** Whether the resource changed since it was opened or last saved. */
  modified: boolean;
}

export interface SaveResult {
  ok?: boolean;
  error?: string;
  files: SavedFile[];
  problems?: string[];
  state?: EditorState;
}

/** The XMI of a resource, or of an element's resource with the element's lines (counted from 1; 0 for none). */
export interface XmiResult {
  ok: boolean;
  error?: string;
  name: string;
  uri: string;
  content: string;
  firstLine: number;
  lastLine: number;
}

export interface LocateResult {
  ok: boolean;
  path?: string[];
  error?: string;
}

/** Where objects are dropped relative to the target. */
export type Where = "before" | "on" | "after";
