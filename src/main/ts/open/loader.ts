/*
 * Opening documents: from the page's URL parameters (?metamodel=<url>&model=<url>, where "new" stands for a new
 * document), from files chosen on the welcome page, or new ones.
 */
import type { SlSpinner } from "@shoelace-style/shoelace";
import { api } from "../api/java";
import type { OpenInfo, OpenResult } from "../api/types";
import { editor } from "../state";
import { $ } from "../util/dom";
import { error, showProblems, toast, warn } from "../util/notify";
import { showEditor, showWelcome } from "../views";

const NEW = "new";

/** Opens what the URL parameters name, or else shows the welcome page. */
export async function openFromUrl(): Promise<void> {
  const params = new URLSearchParams(location.search);
  const metamodelUrl = params.get("metamodel");
  const modelUrl = params.get("model");
  editor.pendingElement = params.get("element");
  if (!metamodelUrl) {
    if (modelUrl) error("A model was given without its metamodel: add ?metamodel=<url>.");
    showWelcome();
    return;
  }
  if (metamodelUrl === NEW) {
    if (modelUrl) {
      showWelcome();
      showProblems("A new model needs an existing metamodel.",
        ["Give the metamodel's URL with ?metamodel=<url>&model=new, or leave out the model to create a new metamodel."]);
      return;
    }
    openNew(null, null);
    return;
  }
  $("loading-text").textContent = "Loading " + [metamodelUrl, modelUrl === NEW ? null : modelUrl].filter(Boolean).join(" and ") + "…";
  try {
    if (modelUrl === NEW) {
      openNew(fileName(metamodelUrl), await fetchText(metamodelUrl));
      return;
    }
    const [mmText, modelText] = await Promise.all([fetchText(metamodelUrl), modelUrl ? fetchText(modelUrl) : null]);
    openFiles(fileName(metamodelUrl), mmText, modelUrl ? fileName(modelUrl) : null, modelText);
  } catch (e) {
    showWelcome();
    showProblems("The files could not be loaded.", [e instanceof Error ? e.message : String(e)]);
  }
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
function fileName(url: string): string {
  try {
    const path = new URL(url, location.href).pathname;
    return decodeURIComponent(path.substring(path.lastIndexOf("/") + 1)) || "model.xmi";
  } catch {
    return url;
  }
}

/** Opens files given as text. Returns whether they could be opened. */
export function openFiles(mmName: string, mmText: string, modelName: string | null, modelText: string | null): boolean {
  const doc = opened(api.open(mmName, mmText, modelName, modelText));
  if (doc?.warnings.length) {
    warn(`Opened with ${doc.warnings.length} warning(s): ${doc.warnings[0]}`);
  }
  return !!doc;
}

/** Opens a new metamodel (mmText null) or a new, empty model conforming to the metamodel. */
export function openNew(mmName: string | null, mmText: string | null): boolean {
  const doc = opened(api.create(mmName, mmText));
  if (doc?.mode === "model") {
    toast(`Right-click ${doc.fileName} and choose New Child to add a root object.`, "primary", "info-circle", 8000);
  }
  return !!doc;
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
