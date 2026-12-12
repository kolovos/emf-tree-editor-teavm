/** Files to open, and the URIs their resources get. */
import type { SourceFile } from "../api/types";

/** Whether a file is a metamodel (Ecore or Emfatic) rather than a model, by its name. */
export function isMetamodelFile(name: string): boolean {
  return /\.(ecore|emf)$/i.test(name);
}

/**
 * The URI for a file chosen from disk, whose real location the page cannot know: file:/<name>, or its path in a
 * dropped folder. Files opened together are in the same folder, so relative references between them resolve.
 */
export function uploadUri(file: File): string {
  const path = (file as File & { webkitRelativePath?: string }).webkitRelativePath || file.name;
  return "file:/" + path.split("/").map(encodeURIComponent).join("/");
}

/** The URI for a file next to another resource: in the same folder as base. */
export function uriNextTo(name: string, base: string | undefined): string {
  if (!base) return "file:/" + encodeURIComponent(name);
  return base.substring(0, base.lastIndexOf("/") + 1) + encodeURIComponent(name);
}

/** Reads a chosen file, with the URI given for it. */
export async function readFile(file: File, uri: string): Promise<SourceFile> {
  return { name: file.name, uri, text: await file.text() };
}
