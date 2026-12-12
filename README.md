# EMF Tree Editor (TeaVM)

A browser-based tree editor for EMF models that works like EMF's reflective editor. EMF, EMF.Edit and Emfatic are compiled to JavaScript with [TeaVM](https://teavm.org), so it needs no server-side code.

- **Model mode** (`?metamodel=…&model=…`): edits XMI models conforming to Ecore (`.ecore`) or Emfatic (`.emf`) metamodels. The metamodels are read-only.
- **Metamodel mode** (`?metamodel=…` only): edits the metamodels themselves as Ecore trees, using EMF's Ecore item providers. Save downloads each as Ecore XMI and as Emfatic.

Both parameters can be repeated to open several files, e.g. `?metamodel=a.ecore&metamodel=b.emf&model=x.xmi&model=y.xmi`. Each resource is a top-level node in the tree; objects can be moved and referenced between them.

Either parameter can be `new` to start from scratch:

- `?metamodel=new` creates a new metamodel holding one empty EPackage, edited in metamodel mode.
- `?metamodel=…&model=new` creates a new, empty model conforming to the metamodel. Add root objects with **New Child** on the resource node.

### Resource URIs

Every resource has a URI. References between resources are resolved against these URIs when files are opened, and saved as paths relative to them (e.g. `../library.xmi#//@writers.1`).

- A file opened from a URL gets its absolute URL, so relative references between files on the same server resolve as they are.
- A file chosen from disk gets `file:/<name>`, since the page cannot know where it is. All such files are in the same folder.
- On the open page, files can also be given by URL (**URL…** next to **Choose…**). Before opening, the URI of each file can be edited, e.g. to `platform:/resource/project/models/library.xmi`. When all files come from URLs and keep them as URIs, the address bar gets the `metamodel`/`model` parameters that reopen them.
- Selecting a resource shows its **URI** in the properties view, where it can be changed (undoably). Saving then writes references from and to it relative to its new URI. Restore Default Value goes back to the URI it was opened with. URIs must be absolute.
- References that cannot be resolved are listed when files are opened. Opening the missing file, or reopening with the right URIs, resolves them.

The file button in the tree header adds a new model (or metamodel, in metamodel mode), opens more files next to the first resource, or opens more files from URLs (each one's URI is its URL; `.ecore` and `.emf` files are metamodels). **Remove from Editor** in the context menu of a resource closes it; it can be undone.

Emfatic files can import other open metamodels by URI (`import "base.ecore";`, relative to the importing file) or namespace URI.

### Links

`element` links to an element: it is selected and revealed when the page opens. Its value is the element's EMF URI fragment, such as `//@books.1` in an XMI model (or the element's ID, if it has one) or `//Book/title` in a metamodel. The address bar follows the selected element, and **Copy Link** in the context menu copies a link to it. Links work for documents opened from URLs, not for uploaded or new ones. Positional fragments such as `//@books.1` change when elements are added, moved or removed above them. Elements in any resource but the first are named `<resource name>#<fragment>`, e.g. `branch.xmi#//@books.0`.

Without parameters, the page asks for files to upload, either through file pickers or by drag-and-drop. It also has **New metamodel** and **New model** buttons.

## Try it

The editor is published at **https://kolovos.github.io/emf-tree-editor-teavm/**.

- [Model mode with the bundled example](https://kolovos.github.io/emf-tree-editor-teavm/?metamodel=examples/library.ecore&model=examples/library.xmi): `?metamodel=examples/library.ecore&model=examples/library.xmi`
- [Metamodel mode with a remote metamodel](https://kolovos.github.io/emf-tree-editor-teavm/?metamodel=https://raw.githubusercontent.com/eclipse-emf/org.eclipse.emf/master/examples/org.eclipse.emf.examples.library/model/extlibrary.ecore): EMF's `extlibrary.ecore`, fetched from GitHub
- [A new model conforming to the bundled library metamodel](https://kolovos.github.io/emf-tree-editor-teavm/?metamodel=examples/library.ecore&model=new): `?metamodel=examples/library.ecore&model=new`
- [An element of the remote metamodel](https://kolovos.github.io/emf-tree-editor-teavm/?metamodel=https://raw.githubusercontent.com/eclipse-emf/org.eclipse.emf/master/examples/org.eclipse.emf.examples.library/model/extlibrary.ecore&element=//Library/stock): `&element=//Library/stock`
- [A new metamodel](https://kolovos.github.io/emf-tree-editor-teavm/?metamodel=new): `?metamodel=new`
- [Two models with references between them](https://kolovos.github.io/emf-tree-editor-teavm/?metamodel=examples/library.ecore&model=examples/library.xmi&model=examples/branch/branch.xmi): `examples/branch/branch.xmi` refers to writers and books in `examples/library.xmi`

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
  - The tag button in the tree header shows, dimmed after each element's label, the containment feature that holds it (e.g. `First Elements`). It is off by default.
  - The layers button shows, under each class, the features it inherits, dimmed and marked with the class that declares them (e.g. `name : EString  from NamedElement`). They are read-only there. It is off by default, and is offered when editing metamodels and in the metamodels panel.
  - The **Aa** button shows or hides element types (e.g. "Writer" in "Writer Agatha Christie"). Elements without a label always show their type. The setting is kept for models and metamodels separately; by default, like EMF's editors, types are shown in models and hidden in metamodels.
- **Metamodels panel:** when editing models, the boxes button in the tree header shows the metamodels they conform to in a panel under the tree. The panel is hidden by default, and whether it is shown is remembered. The metamodels are read-only: selecting in the panel shows their properties in the properties view, where nothing can be changed, and their context menu only has View XMI. The **A→Z** button in the panel's header lists classifiers and features alphabetically (inherited features stay after the class's own); it is off by default and remembered.
- **Context menu:**
  - New Child and New Sibling, from EMF.Edit's child descriptors. On a resource node, New Child creates root objects.
  - Undo and Redo, labelled with the command.
  - Cut, Copy, Paste and Delete. Delete also removes references to the deleted objects. On resources, it is **Remove from Editor**. When the selected object has several features that could hold the clipboard's objects, Paste becomes **Paste Into ▸** with a choice of feature.
  - Go to Type (when editing models), which reveals the element's class in the metamodels panel, opening it if needed.
  - View XMI, which opens the XMI view under the properties: the resource's XMI as it would be saved (a metamodel's Ecore), with XML syntax highlighting and the selected element's lines highlighted. While open, it follows the selection and is updated after every change; it has buttons to refresh, copy and download the XMI, and to close it.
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
- **Saving:** downloads the file. With several files, a dialog offers each one (with its URI), the changed ones, or all. The dirty indicator clears after saving, and the page warns before closing with unsaved changes.
- **Theme:** light or dark.

## Layout

| Path | What |
|---|---|
| `src/main/java/emfeditor/core/` | Plain Java, tested on the JVM. `EditorSession` is the EMF.Edit session's JSON API for the page; it delegates to `TreeNodes` (tree items and element links), `Menus` (context menu, New Child/Sibling), `Clipboard`, `DragDrop` (with `InsertDrop` and `FeatureDropCommand`), `Properties` (including resources' URIs, set with `SetUriCommand`) and `Saver` (with `XmiLocator`, which finds an element's lines in the XMI). `InheritedFeature` is the tree item for a feature shown under a class that inherits it. `SessionContext`, `SessionDomain` and `SessionResourceSet` set up item providers, the editing domain and its resource set, which never loads files on demand; `ModelLoader` reads and writes Ecore, Emfatic and XMI. |
| `src/main/java/emfeditor/Main.java` | Functions exported to JavaScript (`emfOpen`, `emfChildren`, `emfMenu`, …). |
| `src/main/java/emfeditor/teavm/` | TeaVM compiler plugin and replacements that adapt EMF and Xerces to the browser. |
| `src/main/java/org/teavm/classlib/…` | Classes that TeaVM's class library lacks (single-threaded `java.util.concurrent`, …). |
| `src/main/ts/` | The user interface, in TypeScript: `api/` (typed calls of the Java functions and the JSON they return), `tree/` (the tree, refreshing it after commands, selection, drag and drop), `menu/` (context menu, feature chooser), `properties/` (properties view and editors), `open/` (opening files, the welcome page and the URL dialog), `resources.ts` (adding resources), `xmi-view.ts` (the XMI view, highlighted by `util/xml-highlight.ts`), `metamodels.ts` (the metamodels panel and Go to Type), and `commands.ts`, `links.ts`, `save.ts`, `keyboard.ts`, `toolbar.ts`; `main.ts` starts it. |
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
