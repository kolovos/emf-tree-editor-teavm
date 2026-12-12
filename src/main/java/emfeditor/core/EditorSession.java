package emfeditor.core;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.eclipse.emf.common.command.BasicCommandStack;
import org.eclipse.emf.common.command.Command;
import org.eclipse.emf.common.command.CommandStack;
import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EStructuralFeature;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.emf.edit.command.AddCommand;
import org.eclipse.emf.edit.command.RemoveCommand;
import org.eclipse.emf.edit.command.DeleteCommand;
import org.eclipse.emf.edit.domain.AdapterFactoryEditingDomain;
import org.eclipse.emf.edit.provider.AdapterFactoryItemDelegator;
import org.eclipse.emf.edit.provider.ComposedAdapterFactory;

/**
 * An editing session over the resources in one resource set, built on EMF.Edit as EMF's reflective editor is:
 * labels, children, child creation, properties and all changes come from item providers and go through the editing
 * domain's command stack, so they can be undone.
 *
 * <p>In {@link Mode#MODEL} the resources edited are models, and their metamodels are only registered and cannot be
 * changed; in {@link Mode#METAMODEL} the resources are metamodels, edited as Ecore models. Each resource has a URI,
 * which the user can change: references between resources are resolved and saved relative to these URIs.
 *
 * <p>This class is the session's API for the page (see emfeditor.Main): results are JSON, and objects are
 * identified by keys from an {@link IdMap}. The work is done by {@link TreeNodes}, {@link Menus},
 * {@link Clipboard}, {@link DragDrop}, {@link Properties} and {@link Saver}; commands are run and their results
 * reported here.
 */
public class EditorSession {

    public enum Mode { MODEL, METAMODEL }

    public static final String NEW_METAMODEL = "metamodel.ecore";
    public static final String NEW_MODEL = "model.xmi";

    /** How many unresolved references are reported when files are opened. */
    private static final int MAX_UNRESOLVED = 10;

    /** A file to open: its name, the URI for its resource (null or "" for its name) and its contents. */
    public static final class Source {
        public final String name;
        public final String uri;
        public final String text;

        public Source(String name, String uri, String text) {
            this.name = name;
            this.uri = uri;
            this.text = text;
        }

        /** The files in a flat list of [name, uri, text, name, uri, text, ...], as the page passes them. */
        public static List<Source> list(List<String> flat) {
            List<Source> result = new ArrayList<>();
            for (int i = 0; i + 2 < flat.size(); i += 3) {
                result.add(new Source(flat.get(i), flat.get(i + 1), flat.get(i + 2)));
            }
            return result;
        }
    }

    private final Mode mode;
    final ComposedAdapterFactory adapterFactory;
    final AdapterFactoryEditingDomain domain;
    final AdapterFactoryItemDelegator delegator;
    final ResourceSet resourceSet;
    private final SessionContext context;
    /** In model mode, the metamodels, which cannot be changed and are not shown. */
    private final List<Resource> metamodels = new ArrayList<>();
    /** The URI each resource was opened with, for Restore Default Value. */
    final Map<Resource, URI> openedUris = new IdentityHashMap<>();
    private final List<String> warnings = new ArrayList<>();
    final IdMap ids = new IdMap();
    /** Whether classes show the features they inherit, after their own children. */
    boolean showInherited;
    /** The inherited features shown, one item for each class and feature, so that their keys stay the same. */
    private final Map<EClass, Map<EStructuralFeature, InheritedFeature>> inheritedFeatures = new IdentityHashMap<>();

    private final TreeNodes tree = new TreeNodes(this);
    private final Menus menus = new Menus(this);
    private final Clipboard clipboard = new Clipboard(this);
    private final DragDrop dragDrop = new DragDrop(this);
    private final Properties properties = new Properties(this);
    private final Saver saver = new Saver(this);

    private EditorSession(Mode mode, SessionContext context) {
        this.mode = mode;
        this.context = context;
        this.adapterFactory = context.adapterFactory;
        this.domain = context.domain;
        this.delegator = new AdapterFactoryItemDelegator(adapterFactory);
        this.resourceSet = context.resourceSet;
        // Only packages at the top level of a metamodel
        context.domain.packagesOnly = mode == Mode.METAMODEL;
    }

    // ---------------------------------------------------------------- opening

    /**
     * Opens a model (if modelText is not null) conforming to a metamodel, or else the metamodel
     * itself for editing.
     *
     * @param metamodelName file name of the metamodel: Emfatic if it ends with .emf, Ecore otherwise
     * @param metamodelText contents of the metamodel
     * @param modelName file name of the model
     * @param modelText XMI contents of the model, or null to edit the metamodel
     */
    public static EditorSession open(String metamodelName, String metamodelText, String modelName, String modelText)
            throws EditorException {
        if (metamodelText == null) {
            throw new EditorException("No metamodel was given.");
        }
        return open(Collections.singletonList(new Source(metamodelName, null, metamodelText)),
                modelText == null ? Collections.<Source>emptyList()
                        : Collections.singletonList(new Source(
                                modelName == null || modelName.isEmpty() ? NEW_MODEL : modelName, null, modelText)));
    }

    /**
     * Opens models conforming to metamodels, or if there are no models, the metamodels themselves for editing.
     * References between the files are resolved against their URIs.
     */
    public static EditorSession open(List<Source> metamodels, List<Source> models) throws EditorException {
        if (metamodels.isEmpty()) {
            throw new EditorException("No metamodel was given.");
        }
        EditorSession session = new EditorSession(models.isEmpty() ? Mode.METAMODEL : Mode.MODEL,
                new SessionContext());
        List<String> problems = new ArrayList<>();
        boolean several = metamodels.size() + models.size() > 1;
        session.loadMetamodels(metamodels, problems, several);
        if (problems.isEmpty()) {
            session.loadModels(models, problems, several);
        }
        if (!problems.isEmpty()) {
            throw new EditorException(problems);
        }
        session.resolve(session.warnings);
        session.track(session.roots());
        return session;
    }

    /** Opens a new metamodel: a single, empty EPackage. */
    public static EditorSession newMetamodel() {
        EditorSession session = new EditorSession(Mode.METAMODEL, new SessionContext());
        session.track(Collections.singletonList(
                ModelLoader.newMetamodel(session.resourceSet, URI.createURI(NEW_METAMODEL))));
        return session;
    }

    /** Opens a new, empty model conforming to the given metamodel. Root objects are added with New Child. */
    public static EditorSession newModel(String metamodelName, String metamodelText) throws EditorException {
        if (metamodelText == null) {
            throw new EditorException("No metamodel was given.");
        }
        return newModel(Collections.singletonList(new Source(metamodelName, null, metamodelText)));
    }

    /** Opens a new, empty model conforming to the given metamodels, or a new metamodel if there are none. */
    public static EditorSession newModel(List<Source> metamodels) throws EditorException {
        if (metamodels.isEmpty()) {
            return newMetamodel();
        }
        EditorSession session = new EditorSession(Mode.MODEL, new SessionContext());
        List<String> problems = new ArrayList<>();
        session.loadMetamodels(metamodels, problems, metamodels.size() > 1);
        if (!problems.isEmpty()) {
            throw new EditorException(problems);
        }
        session.resolve(session.warnings);
        session.track(Collections.singletonList(session.resourceSet.createResource(URI.createURI(NEW_MODEL))));
        return session;
    }

    /**
     * Loads metamodels: Ecore files first, as Emfatic files may import them. Each one's packages are registered, so
     * that models (and Emfatic imports) find them by namespace URI. Files that fail, e.g. because they import one
     * that comes later, are tried again for as long as others load.
     */
    private void loadMetamodels(List<Source> sources, List<String> problems, boolean several) {
        List<Source> pending = new ArrayList<>();
        for (Source source : sources) {
            if (!ModelLoader.isEmfatic(source.name)) {
                pending.add(source);
            }
        }
        for (Source source : sources) {
            if (ModelLoader.isEmfatic(source.name)) {
                pending.add(source);
            }
        }
        while (!pending.isEmpty()) {
            List<Source> failed = new ArrayList<>();
            List<EditorException> errors = new ArrayList<>();
            for (Source source : pending) {
                try {
                    Resource metamodel = ModelLoader.loadMetamodel(resourceSet, source.name, source.uri, source.text);
                    ModelLoader.registerPackages(resourceSet, metamodel);
                    warnings.addAll(ModelLoader.warnings(metamodel));
                    if (mode == Mode.MODEL) {
                        metamodels.add(metamodel);
                        context.protect(metamodel);
                    }
                } catch (EditorException e) {
                    failed.add(source);
                    errors.add(e);
                }
            }
            if (failed.size() == pending.size()) {
                for (int i = 0; i < failed.size(); i++) {
                    addProblems(problems, errors.get(i), several ? failed.get(i).name : null);
                }
                break;
            }
            pending = failed;
        }
    }

    private void loadModels(List<Source> sources, List<String> problems, boolean several) {
        for (Source source : sources) {
            try {
                Resource model = ModelLoader.loadModel(resourceSet, source.name, source.uri, source.text);
                warnings.addAll(ModelLoader.warnings(model));
            } catch (EditorException e) {
                addProblems(problems, e, several ? source.name : null);
            }
        }
    }

    private static void addProblems(List<String> problems, EditorException e, String fileName) {
        for (String problem : e.getProblems()) {
            problems.add(fileName == null ? problem : fileName + ": " + problem);
        }
    }

    /** Resolves the references between the resources, and reports those that cannot be resolved. */
    private void resolve(List<String> report) {
        EcoreUtil.resolveAll(resourceSet);
        Set<URI> missing = new LinkedHashSet<>();
        for (EObject proxy : EcoreUtil.UnresolvedProxyCrossReferencer.find(resourceSet).keySet()) {
            missing.add(EcoreUtil.getURI(proxy));
        }
        int count = 0;
        for (URI uri : missing) {
            if (count++ == MAX_UNRESOLVED) {
                report.add("... and " + (missing.size() - MAX_UNRESOLVED) + " more unresolved references.");
                break;
            }
            report.add("Unresolved reference to " + uri + ". If its file is open, check that file's URI.");
        }
    }

    /** Makes new or newly opened resources editable, and records their URIs and later changes. */
    private void track(List<Resource> resources) {
        for (Resource resource : resources) {
            context.readOnly.put(resource, Boolean.FALSE);
            openedUris.put(resource, resource.getURI());
            resource.setTrackingModification(true);
        }
    }

    // ---------------------------------------------------------------- adding and removing resources

    /**
     * Adds a new resource, as an undoable command: an empty model in model mode, or a metamodel with an empty
     * package. Its URI is in the same folder as the first resource's.
     */
    public String addNew() {
        URI uri = newUri(mode == Mode.MODEL ? NEW_MODEL : NEW_METAMODEL);
        Resource resource = mode == Mode.MODEL ? resourceSet.getResourceFactoryRegistry().getFactory(uri)
                .createResource(uri) : ModelLoader.newMetamodel(resourceSet, uri);
        resourceSet.getResources().remove(resource);
        track(Collections.singletonList(resource));
        resource.setModified(true);
        AddCommand add = new AddCommand(domain, resourceSet.getResources(), Collections.singleton(resource));
        add.setLabel("New " + (mode == Mode.MODEL ? "Model" : "Metamodel"));
        return execute(add);
    }

    /** A URI for a new file, unused and next to the first resource: model.xmi, model2.xmi, ... */
    private URI newUri(String fileName) {
        List<Resource> roots = roots();
        URI base = roots.isEmpty() ? null : roots.get(0).getURI();
        int dot = fileName.lastIndexOf('.');
        for (int i = 1;; i++) {
            String name = i == 1 ? fileName : fileName.substring(0, dot) + i + fileName.substring(dot);
            URI uri = URI.createURI(name);
            if (base != null && base.isHierarchical() && !base.isRelative()) {
                uri = uri.resolve(base);
            }
            if (resourceSet.getResource(uri, false) == null) {
                return uri;
            }
        }
    }

    /**
     * Adds files to the session: models in model mode, and metamodels, which in model mode only make their classes
     * available. Returns {ok, select, state, warnings} or {ok: false, error, problems}. Opening files cannot be
     * undone.
     */
    public String addFiles(List<Source> newMetamodels, List<Source> models) {
        if (mode == Mode.METAMODEL && !models.isEmpty()) {
            return new Json().beginObject().prop("ok", false).prop("error", "Models cannot be added here.")
                    .prop("problems", Collections.singletonList(
                            "Only metamodels are edited here. Open models with their metamodels from the Open page."))
                    .endObject().toString();
        }
        List<Resource> before = new ArrayList<>(resourceSet.getResources());
        List<String> problems = new ArrayList<>();
        loadMetamodels(newMetamodels, problems, true);
        loadModels(models, problems, true);
        List<Resource> added = new ArrayList<>(resourceSet.getResources());
        added.removeAll(before);
        if (!problems.isEmpty()) {
            for (Resource resource : added) {
                metamodels.remove(resource);
                resourceSet.getResources().remove(resource);
            }
            return new Json().beginObject().prop("ok", false).prop("error", "The files could not be opened.")
                    .prop("problems", problems).endObject().toString();
        }
        List<String> report = new ArrayList<>();
        resolve(report);
        added.removeAll(metamodels);
        track(added);
        return results(added).prop("warnings", report).endObject().toString();
    }

    /** The resources being edited, in the tree's order. */
    List<Resource> roots() {
        List<Resource> result = new ArrayList<>(resourceSet.getResources());
        result.removeAll(metamodels);
        return result;
    }

    /** All metamodels: in metamodel mode, the resources being edited. */
    List<Resource> metamodelResources() {
        return mode == Mode.METAMODEL ? roots() : metamodels;
    }

    /** The URI that the resource was opened with. */
    URI openedUri(Resource resource) {
        URI uri = openedUris.get(resource);
        return uri == null ? resource.getURI() : uri;
    }

    // ---------------------------------------------------------------- accessors

    public Mode getMode() {
        return mode;
    }

    /** The first resource being edited, for tests. */
    public Resource getResource() {
        return roots().get(0);
    }

    /** The resources being edited, for tests. */
    public List<Resource> getResources() {
        return roots();
    }

    public AdapterFactoryEditingDomain getDomain() {
        return domain;
    }

    /** The key of an object, for tests and the page. */
    public String key(Object object) {
        return ids.key(object);
    }

    /** The object with a key, for tests. */
    public Object object(String key) {
        return ids.get(key);
    }

    /** All EPackages of the metamodel, for tests. */
    public List<EPackage> metamodelPackages() {
        List<EPackage> result = new ArrayList<>();
        for (Resource metamodel : metamodelResources()) {
            for (EObject o : metamodel.getContents()) {
                result.add((EPackage) o);
            }
        }
        return result;
    }

    // ---------------------------------------------------------------- tree

    /**
     * Session information: {mode, rootKey, roots: [node], metamodels: [name], warnings, state}. The roots are the
     * resources being edited, the children of the (hidden) node with rootKey.
     */
    public String info() {
        Json json = new Json().beginObject()
                .prop("mode", mode == Mode.MODEL ? "model" : "metamodel")
                .prop("rootKey", ids.key(resourceSet));
        json.key("roots");
        tree.roots(json);
        List<String> names = new ArrayList<>();
        for (Resource metamodel : metamodelResources()) {
            names.add(Labels.resourceName(metamodel));
        }
        json.prop("metamodels", names).prop("warnings", warnings);
        json.key("state");
        state(json);
        return json.endObject().toString();
    }

    /**
     * The metamodels that the models conform to, shown read-only beside them: [node], one per metamodel resource.
     * Empty when editing metamodels, which are the roots then.
     */
    public String metamodelRoots() {
        Json json = new Json().beginArray();
        if (mode == Mode.MODEL) {
            for (Resource metamodel : metamodels) {
                tree.node(json, metamodel);
            }
        }
        return json.endArray().toString();
    }

    /**
     * The class of a model element, in the metamodels shown beside the models: {ok, path: [keys from the metamodel
     * resource down to the class]}, or {ok: false, error}.
     */
    public String typePath(String key) {
        Object object = object(key);
        if (mode != Mode.MODEL || !(object instanceof EObject)) {
            return error("Only model elements have a type in the metamodels.");
        }
        EClass type = ((EObject) object).eClass();
        if (!metamodels.contains(type.eResource())) {
            return error(type.getName() + " is not in the open metamodels.");
        }
        Json json = new Json().beginObject().prop("ok", true);
        json.key("path").beginArray();
        for (String k : path(type)) {
            json.value(k);
        }
        return json.endArray().endObject().toString();
    }

    /** Shows or hides the features that classes inherit, in the tree (after each class's own children). */
    public void setShowInherited(boolean show) {
        showInherited = show;
    }

    /** The features that a class inherits, as tree items, in the order of its eAllStructuralFeatures. */
    List<InheritedFeature> inheritedFeatures(EClass eClass) {
        List<InheritedFeature> result = new ArrayList<>();
        Map<EStructuralFeature, InheritedFeature> items = inheritedFeatures.computeIfAbsent(eClass,
                c -> new IdentityHashMap<>());
        for (EStructuralFeature feature : eClass.getEAllStructuralFeatures()) {
            if (feature.getEContainingClass() != eClass) {
                result.add(items.computeIfAbsent(feature, f -> new InheritedFeature(eClass, f)));
            }
        }
        return result;
    }

    /** The children of a tree node: [node], see {@link TreeNodes#node}. */
    public String children(String key) {
        return tree.children(key);
    }

    /** The URI fragment of an object in the edited resource: {fragment}. */
    public String fragment(String key) {
        return tree.fragment(key);
    }

    /** The object with a URI fragment in the edited resource: {path: [keys from the root down]}, or {error}. */
    public String locate(String fragment) {
        return tree.locate(fragment);
    }

    // ---------------------------------------------------------------- context menu and commands

    /** What can be done with the selected objects, see {@link Menus#menu}. */
    public String menu(List<String> keys) {
        return menus.menu(keys);
    }

    /** Creates a child (or sibling) from the last menu's action with the index. */
    public String createChild(int index, boolean sibling) {
        return menus.createChild(index, sibling);
    }

    /** Deletes objects, or removes resources from the session (which does not delete their files). */
    public String delete(List<String> keys) {
        List<Object> selection = objects(keys);
        if (InheritedFeature.any(selection)) {
            return error("Inherited features can only be deleted from the class that declares them.");
        }
        List<Resource> resources = new ArrayList<>();
        for (Object o : selection) {
            if (o instanceof Resource) {
                resources.add((Resource) o);
            }
        }
        if (resources.isEmpty()) {
            return execute(DeleteCommand.create(domain, selection));
        }
        if (resources.size() < selection.size() || !roots().containsAll(resources)) {
            return error("Resources and objects cannot be deleted together.");
        }
        if (resources.size() == roots().size()) {
            return error("At least one resource must stay open.");
        }
        RemoveCommand remove = new RemoveCommand(domain, resourceSet.getResources(), resources);
        remove.setLabel(resources.size() == 1 ? "Remove Resource" : "Remove Resources");
        return execute(remove);
    }

    /** Whether the resources can be removed: they are all being edited, and not all of them. */
    boolean canRemove(List<Object> selection) {
        List<Resource> roots = roots();
        return !selection.isEmpty() && selection.size() < roots.size() && roots.containsAll(selection);
    }

    public String cut(List<String> keys) {
        return clipboard.cut(keys);
    }

    public String copy(List<String> keys) {
        return clipboard.copy(keys);
    }

    /** Pastes into the object: into the named feature of it, or if that is null, the first that accepts the objects. */
    public String paste(String key, String featureName) {
        return clipboard.paste(key, featureName);
    }

    /** The features of the target that the objects could be dropped into: {features: [{name, label}]}. */
    public String dropFeatures(String targetKey, List<String> keys) {
        return dragDrop.dropFeatures(targetKey, keys);
    }

    /** Whether the objects can be dropped before, on or after the target. */
    public boolean canDrop(String targetKey, String where, boolean copy, List<String> keys) {
        return dragDrop.canDrop(targetKey, where, copy, keys);
    }

    /** Drops the objects before, on or after the target; on it, into the named feature if one is given. */
    public String drop(String targetKey, String where, boolean copy, List<String> keys, String featureName) {
        return dragDrop.drop(targetKey, where, copy, keys, featureName);
    }

    public String undo() {
        CommandStack stack = domain.getCommandStack();
        if (!stack.canUndo()) {
            return error("Nothing to undo.");
        }
        Command command = stack.getUndoCommand();
        stack.undo();
        return result(command.getAffectedObjects());
    }

    public String redo() {
        CommandStack stack = domain.getCommandStack();
        if (!stack.canRedo()) {
            return error("Nothing to redo.");
        }
        stack.redo();
        return result(stack.getMostRecentCommand().getAffectedObjects());
    }

    /** The command stack's state: {dirty, canUndo, undoLabel, canRedo, redoLabel}. */
    public String state() {
        Json json = new Json();
        state(json);
        return json.toString();
    }

    // ---------------------------------------------------------------- properties

    /** The properties of an object, see {@link Properties#properties}. */
    public String properties(String key) {
        return properties.properties(key);
    }

    /** Sets a single-valued text property, converting the text to the attribute's data type. */
    public String setText(String key, int id, String text) {
        return properties.setText(key, id, text);
    }

    public String setBoolean(String key, int id, boolean value) {
        return properties.setBoolean(key, id, value);
    }

    /** Sets a single-valued property to one of its choices (-1 for none). */
    public String setChoice(String key, int id, int choice) {
        return properties.setChoice(key, id, choice);
    }

    /** Sets a many-valued property: to the choices with the indices given, or to data values given as texts. */
    public String setList(String key, int id, List<String> items) {
        return properties.setList(key, id, items);
    }

    /** Restores a property's default value (EMF's "Restore Default Value"). */
    public String reset(String key, int id) {
        return properties.reset(key, id);
    }

    // ---------------------------------------------------------------- saving

    /** The files to save, see {@link Saver#save}. Afterwards the session has no unsaved changes. */
    public String save() {
        return saver.save();
    }

    /** The XMI of a resource, or of an object's resource with its lines (also of the metamodels shown beside models), see {@link Saver#xmi}. Changes nothing. */
    public String xmi(String key) {
        return saver.xmi(object(key));
    }

    // ---------------------------------------------------------------- shared by the parts of the session

    /** The label of an item, as EMF.Edit shows it. */
    String text(Object object) {
        object = InheritedFeature.unwrap(object);
        if (object instanceof Resource) {
            return Labels.resourceName((Resource) object);
        }
        String text = delegator.getText(object);
        if (object instanceof EObject && ((EObject) object).eIsProxy()) {
            text = text + " (unresolved: " + ((EObject) object).eClass().getName() + ")";
        }
        return text == null ? "" : text;
    }

    /** The objects with the keys, without duplicates or unknown keys. */
    List<Object> objects(List<String> keys) {
        List<Object> result = new ArrayList<>();
        for (String key : keys) {
            Object o = ids.get(key);
            if (o != null && !result.contains(o)) {
                result.add(o);
            }
        }
        return result;
    }

    /** The keys of the object's ancestors, from the root down, followed by its own key. */
    List<String> path(Object object) {
        List<String> path = new ArrayList<>();
        Set<Object> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        for (Object o = object; o != null && seen.add(o); o = domain.getParent(o)) {
            path.add(0, ids.key(o));
            if (o instanceof Resource) {
                break;
            }
        }
        return path;
    }

    void state(Json json) {
        CommandStack stack = domain.getCommandStack();
        json.beginObject()
            .prop("dirty", ((BasicCommandStack) stack).isSaveNeeded())
            .prop("canUndo", stack.canUndo())
            .prop("undoLabel", stack.canUndo() ? label(stack.getUndoCommand()) : "")
            .prop("canRedo", stack.canRedo())
            .prop("redoLabel", stack.canRedo() ? label(stack.getRedoCommand()) : "")
            .endObject();
    }

    private static String label(Command command) {
        String label = command.getLabel();
        return label == null ? "" : label;
    }

    /** Executes a command on the command stack, and returns {ok, select: [path], state} or {ok: false, error}. */
    String execute(Command command) {
        if (command == null || !command.canExecute()) {
            if (command != null) {
                command.dispose();
            }
            return error("This action cannot be performed on the selection.");
        }
        try {
            domain.getCommandStack().execute(command);
        } catch (RuntimeException e) {
            return error(ModelLoader.message(e));
        }
        Command executed = domain.getCommandStack().getMostRecentCommand();
        return result(executed == null ? Collections.emptyList() : executed.getAffectedObjects());
    }

    /** A successful result: {ok, select: [path of each affected object in a resource being edited], state}. */
    String result(Collection<?> affected) {
        return results(affected).endObject().toString();
    }

    /** {@link #result(Collection)}, with the object left open for more properties. */
    private Json results(Collection<?> affected) {
        Json json = new Json().beginObject().prop("ok", true);
        json.key("select").beginArray();
        List<Resource> roots = roots();
        for (Object o : affected) {
            if (isShown(o, roots)) {
                json.beginArray();
                for (String k : path(o)) {
                    json.value(k);
                }
                json.endArray();
            }
        }
        json.endArray();
        json.key("state");
        state(json);
        return json;
    }

    /** Whether an object is in the tree: a resource being edited or an item in one. */
    private boolean isShown(Object object, List<Resource> roots) {
        if (object instanceof Resource) {
            return roots.contains(object);
        }
        if (object instanceof EObject) {
            return roots.contains(((EObject) object).eResource());
        }
        // Wrappers and other tree items: shown if their parent chain leads to such a resource
        Object parent = domain.getParent(object);
        return parent != null && isShown(parent, roots);
    }

    /** A failed result: {ok: false, error}. */
    static String error(String message) {
        return new Json().beginObject().prop("ok", false).prop("error", message).endObject().toString();
    }
}
