/** Saving: the document is downloaded; a metamodel as Ecore and as Emfatic. */
import type { SlButton, SlDialog } from "@shoelace-style/shoelace";
import { api } from "./api/java";
import type { SavedFile } from "./api/types";
import { updateState } from "./commands";
import { editor } from "./state";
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
  // A metamodel: offer Ecore and Emfatic
  const list = $("save-files");
  list.innerHTML = "";
  for (const file of result.files) {
    const row = document.createElement("div");
    row.className = "save-file";
    row.innerHTML = `<span>${escapeHtml(file.name)}</span>
      <sl-button size="small"><sl-icon slot="prefix" name="download"></sl-icon>Download</sl-button>`;
    row.querySelector("sl-button")!.addEventListener("click", () => download(file));
    list.append(row);
  }
  $<SlButton>("save-both").onclick = () => {
    result.files.forEach((f, i) => setTimeout(() => download(f), i * 300));
    $<SlDialog>("save-dialog").hide();
  };
  $<SlDialog>("save-dialog").show();
  setStatus("Saved " + result.files.map((f) => f.name).join(" and "));
}

function download(file: SavedFile): void {
  const blob = new Blob([file.content], { type: file.type || "application/octet-stream" });
  const url = URL.createObjectURL(blob);
  const a = Object.assign(document.createElement("a"), { href: url, download: file.name });
  document.body.append(a);
  a.click();
  a.remove();
  setTimeout(() => URL.revokeObjectURL(url), 1000);
}
