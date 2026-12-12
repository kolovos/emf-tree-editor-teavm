/*
 * The EMF tree editor's user interface. All EMF work (loading, item providers, commands, undo, saving) happens in
 * Java compiled by TeaVM (teavm/classes.js), whose exported emf* functions return JSON (see api/). This code renders
 * the results with Wunderbaum (tree) and Shoelace (everything else), and turns user actions into calls of those
 * functions.
 *
 * Parameters: ?metamodel=<url>&model=<url>&element=<URI fragment>. Without them, files are opened from the welcome
 * page.
 */
import { javaLoaded } from "./api/java";
import { setupKeyboard } from "./keyboard";
import { setupPopupMenu } from "./menu/popup";
import { openFromUrl, showLoadFailure } from "./open/loader";
import { setupWelcome } from "./open/welcome";
import { setupResources } from "./resources";
import { setupUrlDialog } from "./open/url-dialog";
import { setupXmiView } from "./xmi-view";
import { setupMetamodels } from "./metamodels";
import { setupListEditor } from "./properties/list-editor";
import { setupToolbar } from "./toolbar";
import { whenDefined } from "./util/dom";

async function start(): Promise<void> {
  if (window.teavmLoadError || !javaLoaded()) {
    showLoadFailure();
    return;
  }
  setupToolbar();
  setupWelcome();
  setupResources();
  setupUrlDialog();
  setupXmiView();
  setupMetamodels();
  setupListEditor();
  setupKeyboard();
  setupPopupMenu();
  await openFromUrl();
}

// Start once the Shoelace components used by the code are defined
whenDefined("sl-dialog", "sl-button", "sl-split-panel", "sl-tooltip", "sl-select", "sl-option", "sl-input",
  "sl-textarea", "sl-checkbox", "sl-menu", "sl-menu-item", "sl-menu-label", "sl-divider", "sl-alert", "sl-icon-button")
  .then(start);
