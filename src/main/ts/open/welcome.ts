/*
 * The welcome page, also used to open other files: metamodels and optionally models, chosen, dropped or given by
 * URL, or a new metamodel or model. Each file is listed with the URI its resource will get, which can be changed before opening.
 * The documents being edited stay open behind the page until other files are opened, so Cancel can return to them.
 */
import type { SlButton, SlDialog, SlInput } from "@shoelace-style/shoelace";
import { api } from "../api/java";
import { updateState } from "../commands";
import { editor } from "../state";
import { $, escapeHtml } from "../util/dom";
import { showEditorView, showWelcome, TITLE } from "../views";
import type { SourceFile } from "../api/types";
import { showProblems } from "../util/notify";
import { isMetamodelFile, uploadUri } from "./files";
import { fetchFile, openFiles, openNew } from "./loader";
import { askForUrls } from "./url-dialog";

type Which = "metamodel" | "model";

/** A file chosen from disk or fetched from a URL, with the URI for its resource. */
interface Chosen {
  name: string;
  text: () => Promise<string>;
  uri: string;
  /** The URL it was fetched from, as entered. */
  url?: string;
}

const chosen: Record<Which, Chosen[]> = { metamodel: [], model: [] };

/** The editor's URL and title while the open page is shown, to restore on Cancel. */
let editingView: { search: string; title: string } | null = null;

/** Replaces the page's URL parameters, e.g. with none for files opened from disk, which have no URL. */
function setSearch(search: string): void {
  history.replaceState(null, "", location.pathname + search);
}

export function showOpenPage(): void {
  editingView = editor.info ? { search: location.search, title: document.title } : null;
  chosen.metamodel = [];
  chosen.model = [];
  $<HTMLInputElement>("metamodel-file").value = $<HTMLInputElement>("model-file").value = "";
  renderLists();
  $("document").hidden = true;
  $<SlButton>("save-button").disabled = true;
  $<SlButton>("undo-button").disabled = $<SlButton>("redo-button").disabled = true;
  setSearch("");
  document.title = TITLE;
  showWelcome();
}

/** Returns from the open page to the documents being edited. */
export function cancelOpen(): void {
  if (!editor.info || !editingView) return;
  setSearch(editingView.search);
  document.title = editingView.title;
  editingView = null;
  showEditorView();
  updateState(api.state());
}

/** Whether the open page can be cancelled with Escape now. */
function canCancel(): boolean {
  return !$("welcome").hidden && !!editor.info && !document.querySelector<SlDialog>("sl-dialog[open]");
}

/** Asks before replacing documents that have unsaved changes. */
function confirmDiscard(): boolean {
  return !editor.info || !editor.dirty || confirm("Discard unsaved changes and open other files?");
}

/** Adds files to a list, replacing one with the same URI. */
function choose(which: Which, files: Chosen[]): void {
  for (const file of files) {
    const list = chosen[which].filter((c) => c.uri !== file.uri);
    list.push(file);
    chosen[which] = list;
  }
  renderLists();
}

const fromDisk = (file: File): Chosen => ({ name: file.name, text: () => file.text(), uri: uploadUri(file) });

/** Fetches files from URLs and adds them to a list; returns whether all could be fetched. */
async function chooseUrls(which: Which, urls: string[]): Promise<boolean> {
  try {
    const files = await Promise.all(urls.map(fetchFile));
    choose(which, files.map((f, i) => ({ name: f.name, text: async () => f.text, uri: f.uri, url: urls[i] })));
    return true;
  } catch (e) {
    showProblems("The files could not be loaded.", [e instanceof Error ? e.message : String(e)]);
    return false;
  }
}

const read = (c: Chosen): Promise<SourceFile> => c.text().then((text) => ({ name: c.name, uri: c.uri, text }));

/**
 * The page's URL parameters that reopen the chosen files: when they all came from URLs and keep their URLs as
 * URIs. Otherwise none, as files from disk have no URL.
 */
function searchFor(metamodels: Chosen[], models: Chosen[]): string {
  const fromUrls = (list: Chosen[]) => list.every((c) => c.url && new URL(c.url, location.href).href === c.uri);
  if (!fromUrls(metamodels) || !fromUrls(models)) return "";
  const params = new URLSearchParams();
  metamodels.forEach((c) => params.append("metamodel", c.url!));
  models.forEach((c) => params.append("model", c.url!));
  return "?" + params.toString().replace(/%2F/g, "/").replace(/%3A/g, ":");
}

function renderLists(): void {
  for (const which of ["metamodel", "model"] as Which[]) {
    const list = $(`${which}-list`);
    list.innerHTML = chosen[which].length ? "" : `<li class="file-list-empty">No file chosen</li>`;
    chosen[which].forEach((c, i) => list.append(fileRow(which, c, i)));
  }
  $<SlButton>("welcome-open").disabled = $<SlButton>("welcome-new-model").disabled = !chosen.metamodel.length;
}

/** A chosen file: its name, its URI (editable) and a button to remove it. */
function fileRow(which: Which, c: Chosen, index: number): HTMLLIElement {
  const li = document.createElement("li");
  li.className = "file-row";
  li.innerHTML = `<div class="file-row-head">
      <span class="file-row-name" title="${escapeHtml(c.url ?? c.name)}">${escapeHtml(c.name)}</span>
      <sl-icon-button name="x" label="Remove ${escapeHtml(c.name)}"></sl-icon-button>
    </div>
    <sl-input size="small" class="file-row-uri" spellcheck="false" autocomplete="off"></sl-input>`;
  const input = li.querySelector<SlInput>("sl-input")!;
  input.value = c.uri;
  input.title = "The URI of " + c.name;
  input.addEventListener("sl-input", () => { c.uri = input.value.trim(); });
  li.querySelector("sl-icon-button")!.addEventListener("click", () => {
    chosen[which].splice(index, 1);
    renderLists();
  });
  return li;
}

async function openChosen(): Promise<void> {
  if (!chosen.metamodel.length || !confirmDiscard()) return;
  const search = searchFor(chosen.metamodel, chosen.model);
  const [metamodels, models] = await Promise.all([
    Promise.all(chosen.metamodel.map(read)), Promise.all(chosen.model.map(read)),
  ]);
  if (openFiles(metamodels, models)) setSearch(search);
}

export function setupWelcome(): void {
  for (const which of ["metamodel", "model"] as Which[]) {
    const input = $<HTMLInputElement>(`${which}-file`);
    input.addEventListener("change", () => {
      choose(which, [...(input.files ?? [])].map(fromDisk));
      input.value = "";
    });
    $(`${which}-choose`).addEventListener("click", () => input.click());
    $(`${which}-url`).addEventListener("click", () =>
      askForUrls(which === "metamodel" ? "URLs of metamodels (.ecore or .emf)" : "URLs of models",
        (urls) => chooseUrls(which, urls)));
  }
  $("welcome-open").addEventListener("click", openChosen);
  $("welcome-cancel").addEventListener("click", cancelOpen);
  document.addEventListener("keydown", (e) => {
    if (e.key === "Escape" && canCancel()) cancelOpen();
  });
  $("welcome-new-metamodel").addEventListener("click", () => {
    if (!confirmDiscard()) return;
    if (openNew([])) setSearch("?metamodel=new");
  });
  $("welcome-new-model").addEventListener("click", async () => {
    if (!chosen.metamodel.length || !confirmDiscard()) return;
    const metamodels = await Promise.all(chosen.metamodel.map(read));
    if (openNew(metamodels)) setSearch("");
  });
  setupDropZone();
}

/** Files can be dropped anywhere on the welcome page: metamodels by extension, the rest as models. */
function setupDropZone(): void {
  const zone = $("drop-zone");
  const welcome = $("welcome");
  welcome.addEventListener("dragover", (e) => {
    if (e.dataTransfer && [...e.dataTransfer.types].includes("Files")) {
      e.preventDefault();
      zone.classList.add("over");
    }
  });
  welcome.addEventListener("dragleave", (e) => {
    if (!welcome.contains(e.relatedTarget as Node | null)) zone.classList.remove("over");
  });
  welcome.addEventListener("drop", (e) => {
    e.preventDefault();
    zone.classList.remove("over");
    const files = [...(e.dataTransfer?.files ?? [])];
    choose("metamodel", files.filter((f) => isMetamodelFile(f.name)).map(fromDisk));
    choose("model", files.filter((f) => !isMetamodelFile(f.name)).map(fromDisk));
  });
}
