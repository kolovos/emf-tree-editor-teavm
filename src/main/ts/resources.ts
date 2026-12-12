/*
 * The resources being edited: each is a top-level node in the tree. New ones can be added, files can be opened next
 * to them (chosen or by URL), and Delete removes them from the editor. A resource's URI is a property, set in the properties view.
 */
import { api } from "./api/java";
import type { SourceFile } from "./api/types";
import { afterCommand } from "./commands";
import { isMetamodelFile, readFile, uriNextTo } from "./open/files";
import { fetchFile, showWarnings } from "./open/loader";
import { askForUrls } from "./open/url-dialog";
import { reloadMetamodels } from "./metamodels";
import { editor, info } from "./state";
import { menuItem, showMenu } from "./menu/popup";
import { $ } from "./util/dom";
import { showProblems } from "./util/notify";

/** Adds a new, empty model (or metamodel, when editing metamodels). */
export function addNewResource(): void {
  afterCommand(api.addNew(), info().mode === "model" ? "Added a new model" : "Added a new metamodel")
    .then(urlNoLongerOpens);
}

/** Lets the user choose files to add. */
export function chooseFilesToAdd(): void {
  $<HTMLInputElement>("add-files-input").click();
}

/**
 * Adds files to the editor: models, and metamodels for them (in model mode metamodels only provide classes).
 * Their URIs put them next to the first resource, so relative references between them resolve.
 */
export async function addFiles(files: File[]): Promise<void> {
  if (!files.length || !editor.tree) return;
  const roots = editor.tree.root.children ?? [];
  const base = roots.length ? (roots[0].data.uri as string | undefined) : undefined;
  const sources: SourceFile[] = [];
  for (const file of files) sources.push(await readFile(file, uriNextTo(file.name, base)));
  await addSources(sources);
}

/** Adds files fetched from URLs; each one's URI is its absolute URL. */
export async function addUrls(urls: string[]): Promise<boolean> {
  let sources: SourceFile[];
  try {
    sources = await Promise.all(urls.map(fetchFile));
  } catch (e) {
    showProblems("The files could not be loaded.", [e instanceof Error ? e.message : String(e)]);
    return false;
  }
  return addSources(sources);
}

/** Adds files that were read: models, and metamodels (.ecore, .emf) for them. Returns whether they were added. */
async function addSources(sources: SourceFile[]): Promise<boolean> {
  if (!sources.length || !editor.tree) return false;
  const metamodels = sources.filter((s) => isMetamodelFile(s.name));
  const models = sources.filter((s) => !isMetamodelFile(s.name));
  const result = api.addFiles(metamodels, models);
  if (!result.ok) {
    showProblems(result.error ?? "The files could not be opened.", result.problems ?? []);
    return false;
  }
  if (info().mode === "model") info().metamodels.push(...metamodels.map(metamodelName));
  if (metamodels.length) reloadMetamodels();
  const names = sources.map((f) => f.name).join(", ");
  await afterCommand(result, "Opened " + names);
  if (result.warnings?.length) showWarnings(result.warnings);
  urlNoLongerOpens();
  return true;
}

/** Asks for URLs of files to add, one per line. */
export function chooseUrlsToAdd(): void {
  askForUrls(info().mode === "model" ? "URLs of models or metamodels (.ecore and .emf files are metamodels)"
    : "URLs of metamodels", addUrls);
}

/** A metamodel's name as the Java side gives it: its URI's last segment, with .ecore for an Emfatic file. */
function metamodelName(file: SourceFile): string {
  return decodeURIComponent(file.uri.substring(file.uri.lastIndexOf("/") + 1)).replace(/\.emf$/i, ".ecore");
}

/** After resources are added the page's URL no longer reopens what is open, so it stops linking to elements. */
function urlNoLongerOpens(): void {
  if (location.search) history.replaceState(null, "", location.pathname);
}

/** The tree header's menu for adding resources. */
function openAddMenu(anchor: HTMLElement): void {
  const model = info().mode === "model";
  const r = anchor.getBoundingClientRect();
  const html = `<sl-menu>
    ${menuItem("new", model ? "New Model" : "New Metamodel", { iconName: "file-earmark-plus" })}
    ${menuItem("files", model ? "Open Models or Metamodels…" : "Open Metamodels…", { iconName: "folder2-open" })}
    ${menuItem("urls", model ? "Open Models or Metamodels from URLs…" : "Open Metamodels from URLs…", { iconName: "link-45deg" })}
  </sl-menu>`;
  showMenu(html, r.left, r.bottom + 2, (value) => {
    if (value === "new") addNewResource();
    else if (value === "files") chooseFilesToAdd();
    else chooseUrlsToAdd();
  });
}

export function setupResources(): void {
  $("add-resource").addEventListener("click", (e) => openAddMenu(e.currentTarget as HTMLElement));
  const input = $<HTMLInputElement>("add-files-input");
  input.addEventListener("change", () => {
    const files = [...(input.files ?? [])];
    input.value = "";
    addFiles(files);
  });
}
