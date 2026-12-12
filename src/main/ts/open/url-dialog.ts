/** A dialog asking for URLs of files, one per line, used to add files to the editor and on the open page. */
import type { SlButton, SlDialog, SlTextarea } from "@shoelace-style/shoelace";
import { $ } from "../util/dom";

let accept: ((urls: string[]) => Promise<boolean>) | null = null;

/**
 * Asks for URLs. accept is given the URLs entered and returns whether they were taken; the dialog stays open
 * (e.g. to correct a URL) if they were not.
 */
export function askForUrls(label: string, accept_: (urls: string[]) => Promise<boolean>): void {
  accept = accept_;
  const input = $<SlTextarea>("url-input");
  input.label = label;
  input.value = "";
  $<SlDialog>("url-dialog").show().then(() => input.focus());
}

async function submit(): Promise<void> {
  const urls = $<SlTextarea>("url-input").value.split(/\s+/).filter(Boolean);
  if (!urls.length || !accept) return;
  const button = $<SlButton>("url-open");
  button.loading = true;
  try {
    if (await accept(urls)) $<SlDialog>("url-dialog").hide();
  } finally {
    button.loading = false;
  }
}

export function setupUrlDialog(): void {
  $("url-open").addEventListener("click", submit);
  $("url-cancel").addEventListener("click", () => $<SlDialog>("url-dialog").hide());
  $("url-input").addEventListener("keydown", (e) => {
    // Ctrl/Cmd+Enter opens, as Enter starts a new line
    const key = e as KeyboardEvent;
    if (key.key === "Enter" && (key.metaKey || key.ctrlKey)) submit();
  });
}
