/**
 * Saving: the resources are downloaded, a metamodel as Ecore and as Emfatic. References between resources are
 * written relative to their URIs. With one file it is downloaded at once; otherwise a dialog offers each file, the
 * changed ones, or all.
 */
import type { SlButton, SlDialog } from "@shoelace-style/shoelace";
import { api } from "./api/java";
import type { SavedFile } from "./api/types";
import { updateState } from "./commands";
import { editor, info } from "./state";
import { $, escapeHtml } from "./util/dom";
import { error, setStatus } from "./util/notify";

export function save(): void {
  if (!editor.info) return;
  const result = api.save();
  if (result.ok === false) {
    error(result.error);
    return;
  }
  for (const problem of result.problems ?? []) error(problem);
  updateState(result.state);
  if (result.files.length === 1) {
    download(result.files[0]);
    setStatus("Saved " + result.files[0].name);
    return;
  }
  const files = result.files;
  const changed = files.filter((f) => f.modified);
  const metamodel = info().mode === "metamodel";
  const resources = new Set(files.map((f) => f.uri)).size;
  $("save-intro").textContent = (resources > 1
    ? "Download the files. Each one belongs at its resource's URI, shown below it, as references between them are relative to these URIs."
    : "Download the metamodel as Ecore XMI, as Emfatic source, or both.")
    + (metamodel && resources > 1 ? " Each metamodel is saved as Ecore XMI and as Emfatic source." : "");
  const list = $("save-files");
  list.innerHTML = "";
  for (const file of files) {
    const row = document.createElement("div");
    row.className = "save-file";
    row.innerHTML = `<div class="save-file-text">
        <span class="save-file-name">${escapeHtml(file.name)}${file.modified ? ` <sl-badge variant="primary" pill>changed</sl-badge>` : ""}</span>
        ${resources > 1 ? `<span class="save-file-uri">${escapeHtml(file.uri)}</span>` : ""}
      </div>
      <sl-button size="small"><sl-icon slot="prefix" name="download"></sl-icon>Download</sl-button>`;
    row.querySelector("sl-button")!.addEventListener("click", () => download(file));
    list.append(row);
  }
  const downloadAll = (chosen: SavedFile[]) => {
    chosen.forEach((f, i) => setTimeout(() => download(f), i * 300));
    $<SlDialog>("save-dialog").hide();
  };
  $<SlButton>("save-all").onclick = () => downloadAll(files);
  const saveChanged = $<SlButton>("save-changed");
  // Only worth offering when some, but not all, files changed
  saveChanged.hidden = !changed.length || changed.length === files.length;
  saveChanged.onclick = () => downloadAll(changed);
  $<SlDialog>("save-dialog").label = metamodel && resources === 1 ? "Save metamodel" : "Save";
  $<SlDialog>("save-dialog").show();
  setStatus("Saved " + (resources > 1 ? `${resources} resources` : files.map((f) => f.name).join(" and ")));
}

export function download(file: Pick<SavedFile, "name" | "content" | "type">): void {
  const blob = new Blob([file.content], { type: file.type || "application/octet-stream" });
  const url = URL.createObjectURL(blob);
  const a = Object.assign(document.createElement("a"), { href: url, download: file.name });
  document.body.append(a);
  a.click();
  a.remove();
  setTimeout(() => URL.revokeObjectURL(url), 1000);
}
