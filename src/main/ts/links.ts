/*
 * Links to elements: ?element=<URI fragment> in the page's URL selects the element, and the address bar follows
 * the active element, so it always links to it. Elements in any resource but the first are named
 * <resource name>#<fragment>.
 */
import { api } from "./api/java";
import { editor } from "./state";
import { reveal } from "./tree/refresh";
import { showProblems, toast, warn } from "./util/notify";

/**
 * Whether the page's URL can reopen what is open, so that it can link to elements in it: the files came from URLs
 * (not uploads) and none is new.
 */
function linkable(): boolean {
  const params = new URLSearchParams(location.search);
  const files = [...params.getAll("metamodel"), ...params.getAll("model")];
  return !!editor.info && params.getAll("metamodel").length > 0 && !files.includes("new");
}

/** The current URL's query with ?element= set to the fragment, or removed when it is null. */
function searchWithElement(fragment: string | null): string {
  // Edit the query text rather than re-encoding it with URLSearchParams, so the other parameters stay as written
  const search = location.search
    .replace(/([?&])element=[^&]*(&|$)/, (_m, before: string, after: string) => (after ? before : ""))
    .replace(/^\?$/, "");
  if (fragment == null) return search;
  // Keep the characters common in fragments (//@books.1, //Book/title) readable
  const value = encodeURIComponent(fragment).replace(/%2F/g, "/").replace(/%40/g, "@").replace(/%3A/g, ":");
  return (search ? search + "&" : "?") + "element=" + value;
}

/** Keeps ?element= in step with the active element, so the address bar always links to it. */
export function updateElementParam(key: string): void {
  if (!linkable()) return;
  const search = searchWithElement(api.fragment(key));
  if (search !== location.search) history.replaceState(null, "", location.pathname + search + location.hash);
}

/** A link to the element, or null if it has none. */
export function elementLink(key: string): string | null {
  const fragment = linkable() ? api.fragment(key) : null;
  return fragment == null ? null : location.origin + location.pathname + searchWithElement(fragment);
}

export async function copyLink(key: string): Promise<void> {
  const link = elementLink(key);
  if (!link) return;
  try {
    await navigator.clipboard.writeText(link);
    toast("Link copied: " + link, "success", "link-45deg");
  } catch {
    showProblems("The link could not be copied to the clipboard.", [link]);
  }
}

/** Reveals and selects the element with the URI fragment; warns and returns false if there is none. */
export async function revealElement(fragment: string): Promise<boolean> {
  const found = api.locate(fragment);
  const node = found.ok && found.path ? await reveal(found.path) : null;
  if (!node) {
    warn(found.error || `Could not show the element ${fragment}.`);
    return false;
  }
  await node.setActive(true);
  node.scrollIntoView();
  return true;
}
