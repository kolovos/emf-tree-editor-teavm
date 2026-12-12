/*
 * Opening documents: from the page's URL parameters (?metamodel=<url>&model=<url>, each repeatable, where "new"
 * stands for a new document), from files chosen on the welcome page, or new ones.
 */
import type { SlSpinner } from "@shoelace-style/shoelace";
import { api } from "../api/java";
import type { OpenInfo, OpenResult, SourceFile } from "../api/types";
import { addNewResource } from "../resources";
import { editor } from "../state";
import { $ } from "../util/dom";
import { error, showProblems, toast, warn } from "../util/notify";
import { showEditor, showWelcome } from "../views";

const NEW = "new";

/**
 * Opens what the URL parameters name, or else shows the welcome page. metamodel and model can each be given more
 * than once; each file's resource gets the file's absolute URL as its URI, so relative references between the files
 * resolve as they do on the server.
 */
export async function openFromUrl(): Promise<void> {
  const params = new URLSearchParams(location.search);
  const metamodelUrls = params.getAll("metamodel").filter(Boolean);
  const modelUrls = params.getAll("model").filter(Boolean);
  editor.pendingElement = params.get("element");
  if (!metamodelUrls.length) {
    if (modelUrls.length) error("A model was given without its metamodel: add ?metamodel=<url>.");
    showWelcome();
    return;
  }
  if (metamodelUrls.includes(NEW)) {
    if (modelUrls.length || metamodelUrls.length > 1) {
      showWelcome();
      showProblems("A new metamodel is created on its own.",
        ["Use ?metamodel=new alone, or give existing metamodels with ?metamodel=<url>&model=new for a new model."]);
      return;
    }
    openNew([]);
    return;
  }
  const newModel = modelUrls.includes(NEW);
  const existing = modelUrls.filter((url) => url !== NEW);
  $("loading-text").textContent = "Loading " + [...metamodelUrls, ...existing].join(", ") + "…";
  try {
    const [metamodels, models] = await Promise.all([
      Promise.all(metamodelUrls.map(fetchFile)), Promise.all(existing.map(fetchFile)),
    ]);
    if (!models.length) {
      if (newModel) openNew(metamodels);
      else openFiles(metamodels, []);
      return;
    }
    if (openFiles(metamodels, models) && newModel) addNewResource();
  } catch (e) {
    showWelcome();
    showProblems("The files could not be loaded.", [e instanceof Error ? e.message : String(e)]);
  }
}

/** Fetches a file, whose resource's URI is its absolute URL. */
export async function fetchFile(url: string): Promise<SourceFile> {
  return { name: fileName(url), uri: new URL(url, location.href).href, text: await fetchText(url) };
}

/** Shows that teavm/classes.js could not be loaded. */
export function showLoadFailure(): void {
  $("loading-text").textContent =
    "Could not load teavm/classes.js. Build it with mvn package and serve target/webapp over HTTP.";
  $("loading").querySelector<SlSpinner>("sl-spinner")!.hidden = true;
}

async function fetchText(url: string): Promise<string> {
  let response: Response;
  try {
    response = await fetch(url);
  } catch (e) {
    const reason = e instanceof Error ? e.message : String(e);
    throw new Error(`Could not fetch ${url}: ${reason}. If it is on another site, that site must allow cross-origin requests (CORS).`);
  }
  if (!response.ok) throw new Error(`Could not fetch ${url}: ${response.status} ${response.statusText}`);
  return response.text();
}

/** The file name at the end of a URL. */
export function fileName(url: string): string {
  try {
    const path = new URL(url, location.href).pathname;
    return decodeURIComponent(path.substring(path.lastIndexOf("/") + 1)) || "model.xmi";
  } catch {
    return url;
  }
}

/** Opens files given as text. Returns whether they could be opened. */
export function openFiles(metamodels: SourceFile[], models: SourceFile[]): boolean {
  const doc = opened(api.open(metamodels, models));
  if (doc?.warnings.length) showWarnings(doc.warnings);
  return !!doc;
}

/** Opens a new metamodel (no metamodels given) or a new, empty model conforming to the metamodels. */
export function openNew(metamodels: SourceFile[]): boolean {
  const doc = opened(api.create(metamodels));
  if (doc?.warnings.length) showWarnings(doc.warnings);
  if (doc?.mode === "model") {
    toast(`Right-click ${doc.roots[0].title} and choose New Child to add a root object.`, "primary", "info-circle", 8000);
  }
  return !!doc;
}

/** Shows warnings from opening files, such as unresolved references: one in a toast, several in a dialog. */
export function showWarnings(warnings: string[]): void {
  if (warnings.length === 1) {
    warn("Opened with a warning: " + warnings[0]);
  } else {
    showProblems(`The files were opened, with ${warnings.length} warnings.`, warnings, "Opened with warnings");
  }
}

/** Shows the document that was opened, or the problems if it could not be; the current document stays open then. */
function opened(result: OpenResult): OpenInfo | null {
  if ("error" in result) {
    if (!editor.info) showWelcome();
    showProblems(result.error, result.problems ?? []);
    return null;
  }
  editor.info = result;
  showEditor();
  return result;
}
