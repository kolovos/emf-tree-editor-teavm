package emfeditor.core;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

import org.eclipse.emf.common.command.BasicCommandStack;
import org.eclipse.emf.common.command.Command;
import org.eclipse.emf.common.command.CommandStack;
import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.edit.command.DeleteCommand;
import org.eclipse.emf.edit.domain.AdapterFactoryEditingDomain;
import org.eclipse.emf.edit.provider.AdapterFactoryItemDelegator;
import org.eclipse.emf.edit.provider.ComposedAdapterFactory;

/**
 * An editing session over one resource, built on EMF.Edit as EMF's reflective editor is:
 * labels, children, child creation, properties and all changes come from item providers and
 * go through the editing domain's command stack, so they can be undone.
 *
 * <p>In {@link Mode#MODEL} the resource is a model and its metamodel is only registered; in
 * {@link Mode#METAMODEL} the resource is the metamodel itself, edited as an Ecore model.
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

    private final Mode mode;
    final ComposedAdapterFactory adapterFactory;
    final AdapterFactoryEditingDomain domain;
    final AdapterFactoryItemDelegator delegator;
    /** The resource being edited. */
    final Resource resource;
    /** The metamodel: the resource itself in metamodel mode. */
    final Resource metamodel;
    final String fileName;
    private final List<String> warnings;
    final IdMap ids = new IdMap();

    private final TreeNodes tree = new TreeNodes(this);
    private final Menus menus = new Menus(this);
    private final Clipboard clipboard = new Clipboard(this);
    private final DragDrop dragDrop = new DragDrop(this);
    private final Properties properties = new Properties(this);
    private final Saver saver = new Saver(this);

    private EditorSession(Mode mode, SessionContext context, Resource resource, Resource metamodel, String fileName,
            List<String> warnings) {
        this.mode = mode;
        this.adapterFactory = context.adapterFactory;
        this.domain = context.domain;
        this.delegator = new AdapterFactoryItemDelegator(adapterFactory);
        this.resource = resource;
        this.metamodel = metamodel;
        this.fileName = fileName;
        this.warnings = warnings;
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
        SessionContext context = new SessionContext();
        Resource metamodel = ModelLoader.loadMetamodel(context.resourceSet, metamodelName, metamodelText);
        List<String> warnings = new ArrayList<>(ModelLoader.warnings(metamodel));
        if (modelText == null) {
            return new EditorSession(Mode.METAMODEL, context, metamodel, metamodel, metamodelName, warnings);
        }
        Resource model = ModelLoader.loadModel(context.prepareModel(metamodel), modelName, modelText);
        warnings.addAll(ModelLoader.warnings(model));
        return new EditorSession(Mode.MODEL, context, model, metamodel,
                modelName == null || modelName.isEmpty() ? NEW_MODEL : modelName, warnings);
    }

    /** Opens a new metamodel: a single, empty EPackage. */
    public static EditorSession newMetamodel() {
        SessionContext context = new SessionContext();
        Resource metamodel = ModelLoader.newMetamodel(context.resourceSet, NEW_METAMODEL);
        return new EditorSession(Mode.METAMODEL, context, metamodel, metamodel, NEW_METAMODEL, new ArrayList<>());
    }

    /** Opens a new, empty model conforming to the given metamodel. Root objects are added with New Child. */
    public static EditorSession newModel(String metamodelName, String metamodelText) throws EditorException {
        if (metamodelText == null) {
            throw new EditorException("No metamodel was given.");
        }
        SessionContext context = new SessionContext();
        Resource metamodel = ModelLoader.loadMetamodel(context.resourceSet, metamodelName, metamodelText);
        List<String> warnings = new ArrayList<>(ModelLoader.warnings(metamodel));
        Resource model = context.prepareModel(metamodel).createResource(URI.createURI(NEW_MODEL));
        return new EditorSession(Mode.MODEL, context, model, metamodel, NEW_MODEL, warnings);
    }

    // ---------------------------------------------------------------- accessors

    public Mode getMode() {
        return mode;
    }

    public Resource getResource() {
        return resource;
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
        for (EObject o : metamodel.getContents()) {
            result.add((EPackage) o);
        }
        return result;
    }

    // ---------------------------------------------------------------- tree

    /** Session information: {mode, fileName, metamodelName, warnings, root: node, state}. */
    public String info() {
        Json json = new Json().beginObject()
                .prop("mode", mode == Mode.MODEL ? "model" : "metamodel")
                .prop("fileName", fileName)
                .prop("metamodelName", metamodel.getURI().lastSegment())
                .prop("warnings", warnings);
        json.key("root");
        tree.node(json, resource);
        json.key("state");
        state(json);
        return json.endObject().toString();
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

    public String delete(List<String> keys) {
        return execute(DeleteCommand.create(domain, objects(keys)));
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

    // ---------------------------------------------------------------- shared by the parts of the session

    /** The label of an item, as EMF.Edit shows it. */
    String text(Object object) {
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
            if (o == resource) {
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

    /** A successful result: {ok, select: [path of each affected object in the resource], state}. */
    String result(Collection<?> affected) {
        Json json = new Json().beginObject().prop("ok", true);
        json.key("select").beginArray();
        for (Object o : affected) {
            if (o == resource || isInResource(o)) {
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
        return json.endObject().toString();
    }

    private boolean isInResource(Object object) {
        if (object instanceof EObject) {
            return ((EObject) object).eResource() == resource;
        }
        // Wrappers and other tree items: shown if their parent chain leads to the resource
        Object parent = domain.getParent(object);
        return parent != null && (parent == resource || isInResource(parent));
    }

    /** A failed result: {ok: false, error}. */
    static String error(String message) {
        return new Json().beginObject().prop("ok", false).prop("error", message).endObject().toString();
    }
}
