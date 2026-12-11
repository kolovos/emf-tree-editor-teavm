# EMF Tree Editor (TeaVM)

A browser-based tree editor for EMF models that works like EMF's reflective editor. EMF, EMF.Edit and Emfatic are compiled to JavaScript with [TeaVM](https://teavm.org), so it needs no server-side code.

- **Model mode** (`?metamodel=…&model=…`): edits an XMI model conforming to an Ecore (`.ecore`) or Emfatic (`.emf`) metamodel. The metamodel is read-only.
- **Metamodel mode** (`?metamodel=…` only): edits the metamodel itself as an Ecore tree, using EMF's Ecore item providers. Save downloads it as Ecore XMI and as Emfatic.

Either parameter can be `new` to start from scratch:

- `?metamodel=new` creates a new metamodel holding one empty EPackage, edited in metamodel mode.
- `?metamodel=…&model=new` creates a new, empty model conforming to the metamodel. Add root objects with **New Child** on the resource node.

`element` links to an element: it is selected and revealed when the page opens. Its value is the element's EMF URI fragment, such as `//@books.1` in an XMI model (or the element's ID, if it has one) or `//Book/title` in a metamodel. The address bar follows the selected element, and **Copy Link** in the context menu copies a link to it. Links work for documents opened from URLs, not for uploaded or new ones. Positional fragments such as `//@books.1` change when elements are added, moved or removed above them.

Without parameters, the page asks for files to upload, either through file pickers or by drag-and-drop. It also has **New metamodel** and **New model** buttons.

## Try it

The editor is published at **https://kolovos.github.io/emf-tree-editor-teavm/**.

- [Model mode with the bundled example](https://kolovos.github.io/emf-tree-editor-teavm/?metamodel=examples/library.ecore&model=examples/library.xmi): `?metamodel=examples/library.ecore&model=examples/library.xmi`
- [Metamodel mode with a remote metamodel](https://kolovos.github.io/emf-tree-editor-teavm/?metamodel=https://raw.githubusercontent.com/eclipse-emf/org.eclipse.emf/master/examples/org.eclipse.emf.examples.library/model/extlibrary.ecore): EMF's `extlibrary.ecore`, fetched from GitHub
- [A new model conforming to the bundled library metamodel](https://kolovos.github.io/emf-tree-editor-teavm/?metamodel=examples/library.ecore&model=new): `?metamodel=examples/library.ecore&model=new`
- [An element of the remote metamodel](https://kolovos.github.io/emf-tree-editor-teavm/?metamodel=https://raw.githubusercontent.com/eclipse-emf/org.eclipse.emf/master/examples/org.eclipse.emf.examples.library/model/extlibrary.ecore&element=//Library/stock): `&element=//Library/stock`
- [A new metamodel](https://kolovos.github.io/emf-tree-editor-teavm/?metamodel=new): `?metamodel=new`

## Build and run

```sh
mvn package                      # runs the JVM tests and writes target/webapp
cd target/webapp && python3 -m http.server 8000
open "http://localhost:8000/?metamodel=examples/library.ecore&model=examples/library.xmi"
```

`mvn package -Pdev` builds an unminified bundle, which is easier to debug.

The user interface is TypeScript (`src/main/ts/`). `mvn package` downloads Node into `target/` (once; it is cached in `~/.m2`), type-checks the code and bundles it into `target/webapp/app.js` with a source map. When working on the UI alone, rebuild just the bundle with `npm run build`, or keep it up to date with `npm run watch` while the page is served from `target/webapp`.

The parameters are URLs, relative to the page or absolute. A URL on another site is fetched only if that site allows cross-origin requests (CORS).

## Deployment

`.github/workflows/pages.yml` builds the site with `mvn package` on every push and publishes `target/webapp` to GitHub Pages. Enable it once in the repository's **Settings → Pages → Source: GitHub Actions**.

## Features

The editor follows the reflective editor's behaviour because it uses EMF.Edit itself (`ReflectiveItemProviderAdapterFactory`, `EcoreItemProviderAdapterFactory`, `AdapterFactoryEditingDomain`):

- **Tree:** EMF.Edit labels and icons, lazy expansion, and multi-selection with Ctrl/⌘-click and Shift-click.
  - Each element shows, dimmed after its label, the containment feature that holds it (e.g. `firstElements`). The tag button in the tree header shows or hides these.
  - The **Aa** button shows or hides element types (e.g. "Writer" in "Writer Agatha Christie"). Elements without a label always show their type. The setting is kept for models and metamodels separately; by default, like EMF's editors, types are shown in models and hidden in metamodels.
- **Context menu:**
  - New Child and New Sibling, from EMF.Edit's child descriptors. On the resource node, New Child creates root objects.
  - Undo and Redo, labelled with the command.
  - Cut, Copy, Paste and Delete. Delete also removes references to the deleted objects. When the selected object has several features that could hold the clipboard's objects, Paste becomes **Paste Into ▸** with a choice of feature.
  - Copy Link, which copies a link to the element (see `element` above).
- **Drag and drop:** drop before, on or after a node (`DragAndDropCommand`). Hold Alt (macOS) or Ctrl to copy instead of moving. When dropping onto an object with several features that could hold the dragged objects, a menu asks which one.
- **Properties view:** built from EMF.Edit property descriptors. It provides:
  - text fields, validated against the attribute's data type
  - checkboxes for booleans
  - dropdowns for enums and single references
  - a dialog editor for many-valued features, like EMF's FeatureEditorDialog
  - Restore Default Value
- **Undo:** every change goes through the command stack.
- **Keyboard:** ⌘/Ctrl + Z/Y/X/C/V/S, and Delete.
- **Saving:** downloads the file. The dirty indicator clears after saving, and the page warns before closing with unsaved changes.
- **Theme:** light or dark.

## Layout

| Path | What |
|---|---|
| `src/main/java/emfeditor/core/` | Plain Java, tested on the JVM. `EditorSession` is the EMF.Edit session's JSON API for the page; it delegates to `TreeNodes` (tree items and element links), `Menus` (context menu, New Child/Sibling), `Clipboard`, `DragDrop` (with `InsertDrop` and `FeatureDropCommand`), `Properties` and `Saver`. `SessionContext` and `SessionDomain` set up item providers and the editing domain; `ModelLoader` reads and writes Ecore, Emfatic and XMI. |
| `src/main/java/emfeditor/Main.java` | Functions exported to JavaScript (`emfOpen`, `emfChildren`, `emfMenu`, …). |
| `src/main/java/emfeditor/teavm/` | TeaVM compiler plugin and replacements that adapt EMF and Xerces to the browser. |
| `src/main/java/org/teavm/classlib/…` | Classes that TeaVM's class library lacks (single-threaded `java.util.concurrent`, …). |
| `src/main/ts/` | The user interface, in TypeScript: `api/` (typed calls of the Java functions and the JSON they return), `tree/` (the tree, refreshing it after commands, selection, drag and drop), `menu/` (context menu, feature chooser), `properties/` (properties view and editors), `open/` (opening files and the welcome page), and `commands.ts`, `links.ts`, `save.ts`, `keyboard.ts`, `toolbar.ts`; `main.ts` starts it. |
| `src/main/webapp/` | `index.html`, `app.css`, EMF icons, examples, and vendored UI libraries. |
| `package.json`, `tsconfig.json` | The UI's build: TypeScript (strict) and esbuild; Wunderbaum and Shoelace are installed for their types only. |
| `scripts/GenerateEmfResources.java` | Regenerates `EmfStrings.java` and `webapp/icons/` from the EMF jars. Run it after changing EMF versions. |
| `scripts/fetch-vendor.sh` | Re-downloads Shoelace, Wunderbaum and Bootstrap Icons into `webapp/vendor/`. |

## Browser adaptations

`BrowserCompatPlugin` rewrites library bytecode at compile time, so the libraries' sources are not changed. It makes these changes:

- EMF's `plugin.properties` strings and icons come from generated tables instead of jar resources.
- JAXP and Xerces factories create the Xerces implementations directly instead of looking them up by class name.
- Xerces' `user.dir`-based resolution of relative system ids uses `file:///`.
- Eclipse platform calls (`Platform.isRunning`, the extension registry, the workspace) report that Eclipse is not running.
