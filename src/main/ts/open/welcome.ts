/*
 * The welcome page, also used to open other files: a metamodel and optionally a model, chosen or dropped, or a new
 * metamodel or model. The document being edited stays open behind it until other files are opened, so Cancel can
 * return to it.
 */
import type { SlButton, SlDialog } from "@shoelace-style/shoelace";
import { api } from "../api/java";
import { updateState } from "../commands";
import { editor } from "../state";
import { $ } from "../util/dom";
import { showEditorView, showWelcome, TITLE } from "../views";
import { openFiles, openNew } from "./loader";

type Which = "metamodel" | "model";

const chosen: Record<Which, File | null> = { metamodel: null, model: null };

/** The editor's URL and title while the open page is shown, to restore on Cancel. */
let editingView: { search: string; title: string } | null = null;

/** Replaces the page's URL parameters, e.g. with none for files opened from disk, which have no URL. */
function setSearch(search: string): void {
  history.replaceState(null, "", location.pathname + search);
}

export function showOpenPage(): void {
  editingView = editor.info ? { search: location.search, title: document.title } : null;
  chosen.metamodel = chosen.model = null;
  $("metamodel-file-name").textContent = $("model-file-name").textContent = "No file chosen";
  $<HTMLInputElement>("metamodel-file").value = $<HTMLInputElement>("model-file").value = "";
  $<SlButton>("welcome-open").disabled = $<SlButton>("welcome-new-model").disabled = true;
  $("document").hidden = true;
  $<SlButton>("save-button").disabled = true;
  $<SlButton>("undo-button").disabled = $<SlButton>("redo-button").disabled = true;
  setSearch("");
  document.title = TITLE;
  showWelcome();
}

/** Returns from the open page to the document being edited. */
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

/** Asks before replacing a document that has unsaved changes. */
function confirmDiscard(): boolean {
  return !editor.info || !editor.dirty || confirm("Discard unsaved changes and open other files?");
}

function choose(which: Which, file: File): void {
  chosen[which] = file;
  $(`${which}-file-name`).textContent = file.name;
  $<SlButton>("welcome-open").disabled = $<SlButton>("welcome-new-model").disabled = !chosen.metamodel;
}

async function openChosen(): Promise<void> {
  const { metamodel, model } = chosen;
  if (!metamodel || !confirmDiscard()) return;
  const [mmText, modelText] = await Promise.all([metamodel.text(), model ? model.text() : null]);
  if (openFiles(metamodel.name, mmText, model ? model.name : null, modelText)) setSearch("");
}

export function setupWelcome(): void {
  const pick = (which: Which) => (e: Event) => {
    const file = (e.target as HTMLInputElement).files?.[0];
    if (file) choose(which, file);
  };
  $("metamodel-file").addEventListener("change", pick("metamodel"));
  $("model-file").addEventListener("change", pick("model"));
  $("welcome-open").addEventListener("click", openChosen);
  $("welcome-cancel").addEventListener("click", cancelOpen);
  document.addEventListener("keydown", (e) => {
    if (e.key === "Escape" && canCancel()) cancelOpen();
  });
  $("welcome-new-metamodel").addEventListener("click", () => {
    if (!confirmDiscard()) return;
    if (openNew(null, null)) setSearch("?metamodel=new");
  });
  $("welcome-new-model").addEventListener("click", async () => {
    const metamodel = chosen.metamodel;
    if (!metamodel || !confirmDiscard()) return;
    if (openNew(metamodel.name, await metamodel.text())) setSearch("");
  });
  setupDropZone();
}

/** Files can be dropped anywhere on the welcome page: metamodels by extension, the rest as the model. */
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
    for (const file of files) {
      const metamodel = /\.(ecore|emf)$/i.test(file.name);
      choose(metamodel || (files.length === 1 && !chosen.metamodel) ? "metamodel" : "model", file);
    }
  });
}
