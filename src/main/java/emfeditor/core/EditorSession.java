package emfeditor.core;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import org.eclipse.emf.common.command.BasicCommandStack;
import org.eclipse.emf.common.command.Command;
import org.eclipse.emf.common.command.CommandStack;
import org.eclipse.emf.common.command.UnexecutableCommand;
import org.eclipse.emf.common.util.Enumerator;
import org.eclipse.emf.ecore.EAnnotation;
import org.eclipse.emf.ecore.EAttribute;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EClassifier;
import org.eclipse.emf.ecore.EDataType;
import org.eclipse.emf.ecore.EEnum;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.EReference;
import org.eclipse.emf.ecore.EStructuralFeature;
import org.eclipse.emf.ecore.EcorePackage;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.emf.edit.command.AddCommand;
import org.eclipse.emf.edit.command.RemoveCommand;
import org.eclipse.emf.edit.command.MoveCommand;
import org.eclipse.emf.edit.command.CommandActionDelegate;
import org.eclipse.emf.edit.command.CommandParameter;
import org.eclipse.emf.edit.command.CopyToClipboardCommand;
import org.eclipse.emf.edit.command.CreateChildCommand;
import org.eclipse.emf.edit.command.CutToClipboardCommand;
import org.eclipse.emf.edit.command.DeleteCommand;
import org.eclipse.emf.edit.command.DragAndDropFeedback;
import org.eclipse.emf.edit.command.PasteFromClipboardCommand;
import org.eclipse.emf.edit.domain.AdapterFactoryEditingDomain;
import org.eclipse.emf.edit.provider.AdapterFactoryItemDelegator;
import org.eclipse.emf.edit.provider.ComposedAdapterFactory;
import org.eclipse.emf.edit.provider.ComposedImage;
import org.eclipse.emf.edit.provider.IItemLabelProvider;
import org.eclipse.emf.edit.provider.IItemPropertyDescriptor;
import org.eclipse.emf.edit.provider.IItemPropertySource;
import org.eclipse.emf.edit.provider.ITreeItemContentProvider;
import org.eclipse.emf.edit.provider.ReflectiveItemProvider;
import org.eclipse.emf.edit.provider.ReflectiveItemProviderAdapterFactory;
import org.eclipse.emf.edit.provider.resource.ResourceItemProviderAdapterFactory;
import org.eclipse.emf.ecore.provider.EcoreItemProviderAdapterFactory;

/**
 * An editing session over one resource, built on EMF.Edit as EMF's reflective editor is:
 * labels, children, child creation, properties and all changes come from item providers and
 * go through the editing domain's command stack, so they can be undone.
 *
 * <p>In {@link Mode#MODEL} the resource is a model and its metamodel is only registered; in
 * {@link Mode#METAMODEL} the resource is the metamodel itself, edited as an Ecore model.
 *
 * <p>Results are JSON, for the page; objects are identified by keys from an {@link IdMap}.
 */
public class EditorSession {

    public enum Mode { MODEL, METAMODEL }

    private final Mode mode;
    private final ComposedAdapterFactory adapterFactory;
    private final AdapterFactoryEditingDomain domain;
    private final AdapterFactoryItemDelegator delegator;
    private final Resource resource;
    private final Resource metamodel;
    private final String fileName;
    private final List<String> warnings;
    private final IdMap ids = new IdMap();

    /** The child descriptors offered by the last {@link #menu(List)}, for {@link #createChild(int, boolean)}. */
    private final List<Object> childDescriptors = new ArrayList<>();
    private final List<Object> siblingDescriptors = new ArrayList<>();
    private Object childOwner;
    private Object siblingOf;

    private EditorSession(Mode mode, ComposedAdapterFactory adapterFactory, AdapterFactoryEditingDomain domain,
            Resource resource, Resource metamodel, String fileName, List<String> warnings) {
        this.mode = mode;
        this.adapterFactory = adapterFactory;
        this.domain = domain;
        this.delegator = new AdapterFactoryItemDelegator(adapterFactory);
        this.resource = resource;
        this.metamodel = metamodel;
        this.fileName = fileName;
        this.warnings = warnings;
    }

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
        Context context = new Context();
        Resource metamodel = ModelLoader.loadMetamodel(context.resourceSet, metamodelName, metamodelText);
        List<String> warnings = new ArrayList<>(ModelLoader.warnings(metamodel));
        if (modelText == null) {
            context.domain.packagesOnly = true;
            return new EditorSession(Mode.METAMODEL, context.adapterFactory, context.domain, metamodel, metamodel,
                    metamodelName, warnings);
        }
        Resource model = ModelLoader.loadModel(context.prepareModel(metamodel), modelName, modelText);
        warnings.addAll(ModelLoader.warnings(model));
        return new EditorSession(Mode.MODEL, context.adapterFactory, context.domain, model, metamodel,
                modelName == null || modelName.isEmpty() ? "model.xmi" : modelName, warnings);
    }

    /** Opens a new metamodel: a single, empty EPackage. */
    public static EditorSession newMetamodel() {
        Context context = new Context();
        Resource metamodel = ModelLoader.newMetamodel(context.resourceSet, NEW_METAMODEL);
        context.domain.packagesOnly = true;
        return new EditorSession(Mode.METAMODEL, context.adapterFactory, context.domain, metamodel, metamodel,
                NEW_METAMODEL, new ArrayList<>());
    }

    /** Opens a new, empty model conforming to the given metamodel. Root objects are added with New Child. */
    public static EditorSession newModel(String metamodelName, String metamodelText) throws EditorException {
        if (metamodelText == null) {
            throw new EditorException("No metamodel was given.");
        }
        Context context = new Context();
        Resource metamodel = ModelLoader.loadMetamodel(context.resourceSet, metamodelName, metamodelText);
        List<String> warnings = new ArrayList<>(ModelLoader.warnings(metamodel));
        Resource model = context.prepareModel(metamodel).createResource(
                org.eclipse.emf.common.util.URI.createURI(NEW_MODEL));
        return new EditorSession(Mode.MODEL, context.adapterFactory, context.domain, model, metamodel,
                NEW_MODEL, warnings);
    }

    public static final String NEW_METAMODEL = "metamodel.ecore";
    public static final String NEW_MODEL = "model.xmi";

    /**
     * EMF's editing domain, able to remove, add and move top-level objects. EMF builds those commands through the
     * item provider of the objects' parent, which for top-level objects is the resource, and the resource's item
     * provider cannot: so cutting, deleting or dragging a top-level object, or pasting or dropping onto the
     * resource, would not work. Here such commands act on the resource's contents directly.
     */
    static final class Domain extends AdapterFactoryEditingDomain {
        /** When editing a metamodel: only packages may be at the top level. */
        boolean packagesOnly;

        Domain(ComposedAdapterFactory adapterFactory, Map<Resource, Boolean> readOnly) {
            super(adapterFactory, new BasicCommandStack(), readOnly);
        }

        @Override
        public Command createCommand(Class<? extends Command> commandClass, CommandParameter parameter) {
            if (!(parameter.getOwner() instanceof Resource)
                    || commandClass != RemoveCommand.class && commandClass != AddCommand.class
                    && commandClass != MoveCommand.class) {
                return super.createCommand(commandClass, parameter);
            }
            Resource resource = (Resource) parameter.getOwner();
            if (isReadOnly(resource)) {
                return UnexecutableCommand.INSTANCE;
            }
            if (commandClass == RemoveCommand.class) {
                return new RemoveCommand(this, resource.getContents(), parameter.getCollection());
            }
            if (commandClass == MoveCommand.class) {
                return new MoveCommand(this, resource.getContents(), parameter.getValue(), parameter.getIndex());
            }
            Collection<?> objects = parameter.getCollection();
            if (objects == null || objects.isEmpty()) {
                return UnexecutableCommand.INSTANCE;
            }
            for (Object o : objects) {
                if (!(o instanceof EObject) || packagesOnly && !(o instanceof EPackage)) {
                    return UnexecutableCommand.INSTANCE;
                }
            }
            return new AddCommand(this, resource.getContents(), objects, parameter.getIndex());
        }
    }

    /** The editing infrastructure shared by every way of opening a session. */
    private static final class Context {
        final ComposedAdapterFactory adapterFactory = new ComposedAdapterFactory();
        final Map<Resource, Boolean> readOnly = new HashMap<>();
        final Domain domain;
        final ResourceSet resourceSet;

        Context() {
            adapterFactory.addAdapterFactory(new ResourceItemProviderAdapterFactory());
            adapterFactory.addAdapterFactory(new EcoreItemProviderAdapterFactory());
            adapterFactory.addAdapterFactory(new ReflectiveItemProviderAdapterFactory());
            domain = new Domain(adapterFactory, readOnly);
            resourceSet = domain.getResourceSet();
            ModelLoader.configure(resourceSet);
            resourceSet.getPackageRegistry().put(EcorePackage.eNS_URI, EcorePackage.eINSTANCE);
        }

        /** Makes the metamodel visible (e.g. as reference choices) but not changeable, and registers its packages. */
        ResourceSet prepareModel(Resource metamodel) {
            readOnly.put(metamodel, Boolean.TRUE);
            ModelLoader.registerPackages(resourceSet, metamodel);
            return resourceSet;
        }
    }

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

    // ---------------------------------------------------------------- tree

    /** Session information: {mode, fileName, warnings, root: node, state}. */
    public String info() {
        Json json = new Json().beginObject()
                .prop("mode", mode == Mode.MODEL ? "model" : "metamodel")
                .prop("fileName", fileName)
                .prop("metamodelName", metamodel.getURI().lastSegment())
                .prop("warnings", warnings);
        json.key("root");
        node(json, resource);
        json.key("state");
        state(json);
        return json.endObject().toString();
    }

    /** The children of a tree node, as an array of nodes. */
    public String children(String key) {
        Json json = new Json().beginArray();
        Object object = ids.get(key);
        if (object != null) {
            for (Object child : domain.getChildren(object)) {
                node(json, child);
            }
        }
        return json.endArray().toString();
    }

    /** A node: {key, title, icon, lazy (whether it has children)}. */
    private void node(Json json, Object object) {
        String title = text(object);
        json.beginObject()
            .prop("key", ids.key(object))
            .prop("title", title)
            .prop("icon", image(delegator.getImage(object)));
        // The type and the rest of the label separately, so the page can show or hide the type. EMF's reflective
        // labels are "<type> <label>" (e.g. "Element a", or just "Element" with no label); Ecore's leave it out.
        String type = object instanceof EObject ? typeText(((EObject) object).eClass()) : null;
        if (type != null) {
            String name = title.equals(type) ? "" : title.startsWith(type + " ") ? title.substring(type.length() + 1) : title;
            json.prop("type", type).prop("name", name);
        }
        EStructuralFeature containing = object instanceof EObject ? ((EObject) object).eContainingFeature() : null;
        if (containing != null) {
            json.prop("feature", featureText(containing));
        }
        ITreeItemContentProvider provider = (ITreeItemContentProvider) adapterFactory.adapt(object,
                ITreeItemContentProvider.class);
        if (provider != null && provider.hasChildren(object)) {
            json.prop("lazy", true);
        }
        json.endObject();
    }

    private static final ReflectiveItemProvider FORMATTER = new ReflectiveItemProvider(null);

    /** The type's name as EMF's reflective editor shows it, e.g. "Element", "EClass", "EData Type". */
    private static String typeText(EClass eClass) {
        String name = eClass.getName() == null ? "" : eClass.getName();
        return FORMATTER.format(name.isEmpty() ? name : name.substring(0, 1).toUpperCase() + name.substring(1), ' ');
    }

    /**
     * A feature's name as EMF.Edit shows it: Ecore's own strings for Ecore's features (e.g. "EStructural Features"),
     * otherwise the reflective editor's formatting of the name (e.g. "First Elements" for firstElements).
     */
    private static String featureText(EStructuralFeature feature) {
        if (feature.getEContainingClass() != null && feature.getEContainingClass().getEPackage() == EcorePackage.eINSTANCE) {
            try {
                return org.eclipse.emf.ecore.provider.EcoreEditPlugin.INSTANCE.getString(
                        "_UI_" + feature.getEContainingClass().getName() + "_" + feature.getName() + "_feature");
            } catch (java.util.MissingResourceException e) {
                // Fall back to formatting the name
            }
        }
        String name = feature.getName() == null ? "" : feature.getName();
        return FORMATTER.format(name.isEmpty() ? name : name.substring(0, 1).toUpperCase() + name.substring(1), ' ');
    }

    private String text(Object object) {
        String text = delegator.getText(object);
        if (object instanceof EObject && ((EObject) object).eIsProxy()) {
            text = text + " (unresolved: " + ((EObject) object).eClass().getName() + ")";
        }
        return text == null ? "" : text;
    }

    /**
     * The page-relative path of an item provider image, or null. In the browser, EMF's images are
     * paths of the form icons/&lt;plugin id&gt;/&lt;path&gt;, to which the build copies them; on the JVM
     * they are URLs into EMF's jars, which are mapped to the same paths. A fragment, such as
     * the #Book of the reflective item provider's Item.gif#Book, names a class, which the page
     * uses to tint the icon as EMF does.
     */
    static String image(Object image) {
        if (image instanceof ComposedImage) {
            List<Object> images = ((ComposedImage) image).getImages();
            return images.isEmpty() ? null : image(images.get(0));
        }
        if (image == null) {
            return null;
        }
        String path = image.toString();
        int icons = path.indexOf("!/icons/");
        if (path.startsWith("jar:") && icons > 0) {
            String jar = path.substring(0, icons);
            String[] segments = jar.split("/");
            // .../<artifact id>/<version>/<artifact id>-<version>.jar
            path = "icons/" + segments[segments.length - 3] + "/" + path.substring(icons + "!/icons/".length());
        }
        return path;
    }

    /**
     * The URI fragment that identifies an object in the edited resource, e.g. //@books.1 in XMI, //Book/title
     * in Ecore, or the object's ID if it has one: {fragment}. The fragment is null for the resource itself and
     * for objects outside it.
     */
    public String fragment(String key) {
        Object object = ids.get(key);
        String fragment = object instanceof EObject && ((EObject) object).eResource() == resource
                ? resource.getURIFragment((EObject) object) : null;
        return new Json().beginObject().prop("fragment", fragment).endObject().toString();
    }

    /**
     * Finds the object with the given URI fragment in the edited resource: {path: [keys from the root down]},
     * so the page can reveal it, or {error}.
     */
    public String locate(String fragment) {
        EObject object = null;
        try {
            object = fragment == null || fragment.isEmpty() ? null : resource.getEObject(fragment);
        } catch (RuntimeException e) {
            // A malformed fragment, e.g. //@books.x
        }
        if (object == null || object.eResource() != resource) {
            return error("There is no element " + fragment + " in " + fileName + ".");
        }
        Json json = new Json().beginObject().prop("ok", true);
        json.key("path").beginArray();
        for (String k : path(object)) {
            json.value(k);
        }
        return json.endArray().endObject().toString();
    }

    /** The keys of the object's ancestors, from the root down, followed by its own key. */
    private List<String> path(Object object) {
        List<String> path = new ArrayList<>();
        Set<Object> seen = Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        for (Object o = object; o != null && seen.add(o); o = domain.getParent(o)) {
            path.add(0, ids.key(o));
            if (o == resource) {
                break;
            }
        }
        return path;
    }

    // ---------------------------------------------------------------- commands

    /** The command stack's state: {dirty, canUndo, undoLabel, canRedo, redoLabel}. */
    public String state() {
        Json json = new Json();
        state(json);
        return json.toString();
    }

    private void state(Json json) {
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

    /**
     * What can be done with the selected objects: {newChild: [action], newSibling: [action],
     * canCut, canCopy, canPaste, canDelete, state}, where an action is {index, label, icon}.
     */
    public String menu(List<String> keys) {
        List<Object> selection = objects(keys);
        childDescriptors.clear();
        siblingDescriptors.clear();
        childOwner = null;
        siblingOf = null;

        Json json = new Json().beginObject();
        json.key("newChild").beginArray();
        if (selection.size() == 1) {
            childOwner = selection.get(0);
            if (childOwner == resource) {
                for (EClass eClass : rootClasses()) {
                    childDescriptors.add(eClass);
                    json.beginObject()
                        .prop("index", childDescriptors.size() - 1)
                        .prop("label", eClass.getName())
                        .prop("icon", image(delegator.getImage(eClass)))
                        .endObject();
                }
            } else {
                addChildActions(json, childOwner, domain.getNewChildDescriptors(childOwner, null), selection,
                        childDescriptors);
            }
        }
        json.endArray();
        json.key("newSibling").beginArray();
        if (selection.size() == 1 && selection.get(0) != resource) {
            siblingOf = selection.get(0);
            Object parent = domain.getParent(siblingOf);
            if (parent != null && parent != resource) {
                addChildActions(json, parent, domain.getNewChildDescriptors(null, siblingOf), selection,
                        siblingDescriptors);
            } else if (parent == resource) {
                for (EClass eClass : rootClasses()) {
                    siblingDescriptors.add(eClass);
                    json.beginObject()
                        .prop("index", siblingDescriptors.size() - 1)
                        .prop("label", eClass.getName())
                        .prop("icon", image(delegator.getImage(eClass)))
                        .endObject();
                }
            }
        }
        json.endArray();
        boolean editable = !selection.isEmpty() && !selection.contains(resource);
        json.prop("canCut", editable && CutToClipboardCommand.create(domain, selection).canExecute());
        json.prop("canCopy", editable && CopyToClipboardCommand.create(domain, selection).canExecute());
        boolean canPaste = selection.size() == 1 && domain.getClipboard() != null
                && !domain.getClipboard().isEmpty()
                && PasteFromClipboardCommand.create(domain, selection.get(0), null).canExecute();
        json.prop("canPaste", canPaste);
        // Where the clipboard's objects can go, when there is a choice
        featureNames(json, "pasteFeatures", canPaste
                ? containmentFeatures(selection.get(0), domain.getClipboard()) : new ArrayList<>());
        json.prop("canDelete", editable && DeleteCommand.create(domain, selection).canExecute());
        json.key("state");
        state(json);
        return json.endObject().toString();
    }

    private void addChildActions(Json json, Object owner, Collection<?> descriptors, List<Object> selection,
            List<Object> store) {
        List<String[]> actions = new ArrayList<>(); // {index, label, icon, annotation source or null}
        int annotations = 0;
        for (Object descriptor : descriptors) {
            Command command = CreateChildCommand.create(domain, owner, descriptor, selection);
            if (!command.canExecute()) {
                command.dispose();
                continue;
            }
            store.add(descriptor);
            String label = command instanceof CommandActionDelegate
                    ? ((CommandActionDelegate) command).getText() : command.getLabel();
            Object icon = command instanceof CommandActionDelegate ? ((CommandActionDelegate) command).getImage() : null;
            Object value = descriptor instanceof CommandParameter ? ((CommandParameter) descriptor).getValue() : null;
            boolean annotation = value instanceof EAnnotation;
            if (annotation) {
                annotations++;
            }
            actions.add(new String[] { String.valueOf(store.size() - 1), label, image(icon),
                    annotation ? String.valueOf(((EAnnotation) value).getSource()) : null });
            command.dispose();
        }
        // EMF's Ecore item providers offer an EAnnotation for each annotation source in use (e.g. GenModel's)
        // as well as one with no source, all labelled "EAnnotation". Like EMF's Ecore editor, group them in a
        // submenu (group) and add the source to their labels.
        String group = null;
        for (String[] action : actions) {
            if (action[3] != null && annotations > 1) {
                if (group == null) {
                    group = action[1];
                }
                if (!"null".equals(action[3])) {
                    action[1] = group + " - " + action[3];
                }
            }
        }
        for (String[] action : actions) {
            json.beginObject()
                .prop("index", Integer.parseInt(action[0]))
                .prop("label", action[1])
                .prop("icon", action[2]);
            if (action[3] != null && annotations > 1) {
                json.prop("group", group);
            }
            json.endObject();
        }
    }

    /**
     * The classes whose instances can be added at the top level of the resource: EPackage when
     * editing a metamodel, and the metamodel's concrete classes when editing a model.
     */
    private List<EClass> rootClasses() {
        List<EClass> result = new ArrayList<>();
        if (mode == Mode.METAMODEL) {
            result.add(EcorePackage.Literals.EPACKAGE);
            return result;
        }
        for (java.util.Iterator<EObject> i = metamodel.getAllContents(); i.hasNext(); ) {
            EObject o = i.next();
            if (o instanceof EClass) {
                EClass eClass = (EClass) o;
                if (!eClass.isAbstract() && !eClass.isInterface()
                        && !"java.util.Map$Entry".equals(eClass.getInstanceClassName())) {
                    result.add(eClass);
                }
            }
        }
        return result;
    }

    /** Creates a child (or sibling) from the last menu's descriptor with the index. */
    public String createChild(int index, boolean sibling) {
        List<Object> descriptors = sibling ? siblingDescriptors : childDescriptors;
        if (index < 0 || index >= descriptors.size()) {
            return error("That action is no longer available.");
        }
        Object descriptor = descriptors.get(index);
        Object anchor = sibling ? siblingOf : childOwner;
        Command command;
        if (descriptor instanceof EClass) {
            EObject root = EcoreUtil.create((EClass) descriptor);
            if (sibling) {
                int position = resource.getContents().indexOf(anchor);
                command = new AddCommand(domain, resource.getContents(), Collections.singleton(root), position + 1);
            } else {
                command = new AddCommand(domain, resource.getContents(), Collections.singleton(root));
            }
        } else if (sibling) {
            command = CreateChildCommand.create(domain, domain.getParent(anchor), descriptor,
                    Collections.singletonList(anchor));
        } else {
            command = CreateChildCommand.create(domain, anchor, descriptor, Collections.singletonList(anchor));
        }
        return execute(command);
    }

    public String delete(List<String> keys) {
        return execute(DeleteCommand.create(domain, objects(keys)));
    }

    public String cut(List<String> keys) {
        return execute(CutToClipboardCommand.create(domain, objects(keys)));
    }

    public String copy(List<String> keys) {
        return execute(CopyToClipboardCommand.create(domain, objects(keys)));
    }

    /** Pastes into the object: into the named feature of it, or if that is null, the first that accepts the objects. */
    public String paste(String key, String featureName) {
        Object owner = ids.get(key);
        return execute(PasteFromClipboardCommand.create(domain, owner, feature(owner, featureName)));
    }

    /**
     * The features of the owner that could each hold all the objects as its children, i.e. where a drop onto it or
     * a paste into it could put them. When there are several, the page asks which one.
     */
    private List<EReference> containmentFeatures(Object owner, Collection<?> objects) {
        List<EReference> result = new ArrayList<>();
        if (!(owner instanceof EObject) || objects == null || objects.isEmpty()) {
            return result;
        }
        for (EReference reference : ((EObject) owner).eClass().getEAllContainments()) {
            if (!reference.isMany() || !reference.isChangeable() || reference.isDerived()) {
                continue;
            }
            boolean fits = true;
            for (Object o : objects) {
                fits &= reference.getEReferenceType().isInstance(o);
            }
            if (!fits) {
                continue;
            }
            Command add = AddCommand.create(domain, owner, reference, objects);
            if (add.canExecute()) {
                result.add(reference);
            }
            add.dispose();
        }
        return result;
    }

    private static Object feature(Object owner, String name) {
        return name == null || name.isEmpty() || !(owner instanceof EObject)
                ? null : ((EObject) owner).eClass().getEStructuralFeature(name);
    }

    /** The features as [{name, label}]: name identifies the feature, label is how EMF.Edit shows it. */
    private static void featureNames(Json json, String key, List<EReference> features) {
        json.key(key).beginArray();
        for (EReference feature : features) {
            json.beginObject().prop("name", feature.getName()).prop("label", featureText(feature)).endObject();
        }
        json.endArray();
    }

    /** The features of the target that the objects could be dropped into: {features: [{name, label}]}. */
    public String dropFeatures(String targetKey, List<String> keys) {
        Json json = new Json().beginObject();
        featureNames(json, "features", containmentFeatures(ids.get(targetKey), objects(keys)));
        return json.endObject().toString();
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

    /** The command for dropping the objects before, on or after the target; on it, into the named feature if given. */
    private Command dragAndDrop(String targetKey, String where, boolean copy, List<String> keys, String featureName) {
        Object target = ids.get(targetKey);
        List<Object> dragged = objects(keys);
        if (target == null || dragged.isEmpty()) {
            return null;
        }
        String place = where == null ? "on" : where;
        if (!"on".equals(place)) {
            // Only packages at the top level of a metamodel
            if (mode == Mode.METAMODEL && target instanceof EObject && ((EObject) target).eContainer() == null) {
                for (Object o : dragged) {
                    if (!(o instanceof EPackage)) {
                        return UnexecutableCommand.INSTANCE;
                    }
                }
            }
            return InsertDrop.create(domain, target, "after".equals(place), copy, dragged);
        }
        // Only the operation asked for: EMF would otherwise fall back to another, e.g. copy when a move is impossible
        int operation = copy ? DragAndDropFeedback.DROP_COPY : DragAndDropFeedback.DROP_MOVE;
        Object feature = null;
        if (target instanceof EObject) {
            // Into the chosen feature, or the only one that can hold the objects (the page asks if there are several)
            feature = feature(target, featureName);
            if (feature == null) {
                List<EReference> features = containmentFeatures(target, dragged);
                if (features.isEmpty()) {
                    return UnexecutableCommand.INSTANCE;
                }
                feature = features.get(0);
            }
        } else if (target == resource && mode == Mode.METAMODEL) {
            // Only packages at the top level of a metamodel
            for (Object o : dragged) {
                if (!(o instanceof EPackage)) {
                    return UnexecutableCommand.INSTANCE;
                }
            }
        }
        return new FeatureDropCommand(domain, target, feature, operation, dragged);
    }

    /** Whether the objects can be dropped there. */
    public boolean canDrop(String targetKey, String where, boolean copy, List<String> keys) {
        Command command = dragAndDrop(targetKey, where, copy, keys, null);
        boolean result = command != null && command.canExecute();
        if (command != null) {
            command.dispose();
        }
        return result;
    }

    /** Drops the objects before, on or after the target; on it, into the named feature if one is given. */
    public String drop(String targetKey, String where, boolean copy, List<String> keys, String featureName) {
        Command command = dragAndDrop(targetKey, where, copy, keys, featureName);
        return command == null ? error("Nothing to drop.") : execute(command);
    }

    /** Executes a command on the command stack, and returns {ok, select: [path], state} or {ok: false, error}. */
    private String execute(Command command) {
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

    private String result(Collection<?> affected) {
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

    private static String error(String message) {
        return new Json().beginObject().prop("ok", false).prop("error", message).endObject().toString();
    }

    private List<Object> objects(List<String> keys) {
        List<Object> result = new ArrayList<>();
        for (String key : keys) {
            Object o = ids.get(key);
            if (o != null && !result.contains(o)) {
                result.add(o);
            }
        }
        return result;
    }

    // ---------------------------------------------------------------- properties

    /**
     * The properties of an object, as {title, icon, rows: [row]}. A row is {id, name, category,
     * description, editable, kind, display, ...} where kind is:
     * <ul>
     * <li>text: value (string), multiLine</li>
     * <li>boolean: value (boolean)</li>
     * <li>choice: choices [{label, icon}], selected (index, or -1)</li>
     * <li>list: items [{label}], and either choices [{label, icon}] with selected [index],
     * or values [string] for a list of data values; unique</li>
     * <li>readonly: only display</li>
     * </ul>
     */
    public String properties(String key) {
        Object object = ids.get(key);
        Json json = new Json().beginObject();
        if (object == null) {
            return json.key("rows").beginArray().endArray().endObject().toString();
        }
        json.prop("title", text(object)).prop("icon", image(delegator.getImage(object)));
        json.key("rows").beginArray();
        List<IItemPropertyDescriptor> descriptors = descriptors(object);
        for (int i = 0; i < descriptors.size(); i++) {
            IItemPropertyDescriptor descriptor = descriptors.get(i);
            json.beginObject()
                .prop("id", i)
                .prop("name", descriptor.getDisplayName(object))
                .prop("category", descriptor.getCategory(object))
                .prop("description", descriptor.getDescription(object));
            property(json, object, descriptor);
            json.endObject();
        }
        json.endArray();
        return json.endObject().toString();
    }

    private List<IItemPropertyDescriptor> descriptors(Object object) {
        List<IItemPropertyDescriptor> descriptors = delegator.getPropertyDescriptors(object);
        return descriptors == null ? Collections.emptyList() : descriptors;
    }

    private void property(Json json, Object object, IItemPropertyDescriptor descriptor) {
        Object value = value(object, descriptor);
        IItemLabelProvider labels = descriptor.getLabelProvider(object);
        String display = displayText(object, descriptor, value, labels);
        json.prop("display", display);
        Object feature = descriptor.getFeature(object);
        boolean editable = descriptor.canSetProperty(object) && !isReadOnly(object);
        json.prop("editable", editable);
        if (!editable) {
            json.prop("kind", "readonly");
            return;
        }
        boolean many = descriptor.isMany(object);
        List<Object> choices = choices(object, descriptor);
        if (many) {
            json.prop("kind", "list");
            boolean unique = !(feature instanceof EStructuralFeature) || ((EStructuralFeature) feature).isUnique();
            json.prop("unique", unique);
            List<?> items = value instanceof Collection ? new ArrayList<>((Collection<?>) value) : Collections.emptyList();
            json.key("items").beginArray();
            for (Object item : items) {
                json.beginObject().prop("label", labelOf(labels, item)).endObject();
            }
            json.endArray();
            if (choices != null) {
                choices(json, choices, labels);
                json.key("selected").beginArray();
                for (Object item : items) {
                    json.value(choices.indexOf(item));
                }
                json.endArray();
            } else {
                EDataType type = dataType(feature);
                json.key("values").beginArray();
                for (Object item : items) {
                    json.value(type == null ? String.valueOf(item) : EcoreUtil.convertToString(type, item));
                }
                json.endArray();
            }
        } else if (choices != null) {
            json.prop("kind", "choice");
            choices(json, choices, labels);
            json.prop("selected", choices.indexOf(value));
        } else if (isBoolean(feature)) {
            json.prop("kind", "boolean");
            json.prop("value", Boolean.TRUE.equals(value));
        } else {
            EDataType type = dataType(feature);
            json.prop("kind", "text");
            json.prop("multiLine", descriptor.isMultiLine(object));
            json.prop("value", value == null ? "" : type == null ? String.valueOf(value)
                    : EcoreUtil.convertToString(type, value));
        }
    }

    private void choices(Json json, List<Object> choices, IItemLabelProvider labels) {
        json.key("choices").beginArray();
        for (Object choice : choices) {
            json.beginObject()
                .prop("label", labelOf(labels, choice))
                .prop("icon", choice == null ? null : image(delegator.getImage(choice)))
                .endObject();
        }
        json.endArray();
    }

    private static String labelOf(IItemLabelProvider labels, Object value) {
        if (value == null) {
            return "";
        }
        String label = labels.getText(value);
        return label == null ? "" : label;
    }

    private String displayText(Object object, IItemPropertyDescriptor descriptor, Object value, IItemLabelProvider labels) {
        Object raw = descriptor.getPropertyValue(object);
        if (raw instanceof IItemLabelProvider) {
            String text = ((IItemLabelProvider) raw).getText(object);
            if (text != null) {
                return text;
            }
        }
        if (value instanceof Collection) {
            List<String> parts = new ArrayList<>();
            for (Object item : (Collection<?>) value) {
                parts.add(labelOf(labels, item));
            }
            return String.join(", ", parts);
        }
        return labelOf(labels, value);
    }

    /** The property's value, unwrapped from EMF.Edit's PropertyValueWrapper. */
    private static Object value(Object object, IItemPropertyDescriptor descriptor) {
        Object value = descriptor.getPropertyValue(object);
        if (value instanceof IItemPropertySource) {
            value = ((IItemPropertySource) value).getEditableValue(object);
        }
        return value;
    }

    /** The choices for a property, sorted as EMF's property sheet shows them, or null for free values. */
    private static List<Object> choices(Object object, IItemPropertyDescriptor descriptor) {
        Collection<?> values = descriptor.getChoiceOfValues(object);
        if (values == null) {
            return null;
        }
        List<Object> result = new ArrayList<>(values);
        if (descriptor.isSortChoices(object)) {
            IItemLabelProvider labels = descriptor.getLabelProvider(object);
            result.sort(Comparator.comparing((Object o) -> labelOf(labels, o).toLowerCase()));
        }
        return result;
    }

    private static EDataType dataType(Object feature) {
        if (feature instanceof EAttribute) {
            EClassifier type = ((EAttribute) feature).getEType();
            return type instanceof EDataType ? (EDataType) type : null;
        }
        return null;
    }

    private static boolean isBoolean(Object feature) {
        EDataType type = dataType(feature);
        if (type == null) {
            return false;
        }
        Class<?> c = type.getInstanceClass();
        return c == boolean.class || c == Boolean.class;
    }

    private boolean isReadOnly(Object object) {
        return object instanceof EObject && ((EObject) object).eResource() != null
                && domain.isReadOnly(((EObject) object).eResource());
    }

    private IItemPropertyDescriptor descriptor(Object object, int id) {
        List<IItemPropertyDescriptor> descriptors = descriptors(object);
        return id >= 0 && id < descriptors.size() ? descriptors.get(id) : null;
    }

    /** Sets a single-valued text property, converting the text to the attribute's data type. */
    public String setText(String key, int id, String text) {
        Object object = ids.get(key);
        IItemPropertyDescriptor descriptor = object == null ? null : descriptor(object, id);
        if (descriptor == null || !descriptor.canSetProperty(object)) {
            return error("This property cannot be changed.");
        }
        Object value;
        try {
            value = fromText(descriptor.getFeature(object), text);
        } catch (RuntimeException e) {
            return error("'" + text + "' is not a valid value: " + ModelLoader.message(e));
        }
        return set(object, descriptor, value);
    }

    private static Object fromText(Object feature, String text) {
        EDataType type = dataType(feature);
        if (type == null) {
            return text;
        }
        Class<?> c = type.getInstanceClass();
        if (text.isEmpty() && c != String.class) {
            if (c != null && c.isPrimitive()) {
                throw new IllegalArgumentException("a value is required");
            }
            return null;
        }
        Object value = EcoreUtil.createFromString(type, text);
        if (value == null && !text.isEmpty() && c != String.class) {
            throw new IllegalArgumentException("it cannot be converted to " + type.getName());
        }
        return value;
    }

    public String setBoolean(String key, int id, boolean value) {
        Object object = ids.get(key);
        IItemPropertyDescriptor descriptor = object == null ? null : descriptor(object, id);
        if (descriptor == null || !descriptor.canSetProperty(object)) {
            return error("This property cannot be changed.");
        }
        return set(object, descriptor, value);
    }

    /** Sets a single-valued property to one of its choices (-1 for none). */
    public String setChoice(String key, int id, int choice) {
        Object object = ids.get(key);
        IItemPropertyDescriptor descriptor = object == null ? null : descriptor(object, id);
        List<Object> choices = descriptor == null ? null : choices(object, descriptor);
        if (choices == null || !descriptor.canSetProperty(object) || choice >= choices.size()) {
            return error("This property cannot be changed.");
        }
        return set(object, descriptor, choice < 0 ? null : choices.get(choice));
    }

    /**
     * Sets a many-valued property: to the choices with the indices given for a property with
     * choices, or else to data values converted from the texts given.
     */
    public String setList(String key, int id, List<String> items) {
        Object object = ids.get(key);
        IItemPropertyDescriptor descriptor = object == null ? null : descriptor(object, id);
        if (descriptor == null || !descriptor.canSetProperty(object) || !descriptor.isMany(object)) {
            return error("This property cannot be changed.");
        }
        List<Object> choices = choices(object, descriptor);
        List<Object> values = new ArrayList<>();
        Object feature = descriptor.getFeature(object);
        try {
            for (String item : items) {
                if (choices != null) {
                    values.add(choices.get(Integer.parseInt(item)));
                } else {
                    Object value = fromText(feature, item);
                    if (value == null) {
                        throw new IllegalArgumentException("a value is required");
                    }
                    values.add(value);
                }
            }
        } catch (RuntimeException e) {
            return error("Invalid value: " + ModelLoader.message(e));
        }
        if (feature instanceof EStructuralFeature && ((EStructuralFeature) feature).isUnique()) {
            values = new ArrayList<>(new LinkedHashSet<>(values));
        }
        return set(object, descriptor, values);
    }

    /** Restores a property's default value (EMF's "Restore Default Value"). */
    public String reset(String key, int id) {
        Object object = ids.get(key);
        IItemPropertyDescriptor descriptor = object == null ? null : descriptor(object, id);
        if (descriptor == null || !descriptor.canSetProperty(object)) {
            return error("This property cannot be changed.");
        }
        return change(object, () -> descriptor.resetPropertyValue(object));
    }

    private String set(Object object, IItemPropertyDescriptor descriptor, Object value) {
        Object current = value(object, descriptor);
        if (current instanceof Collection && value instanceof Collection) {
            if (new ArrayList<>((Collection<?>) current).equals(value)) {
                return result(Collections.emptyList());
            }
        } else if (Objects.equals(current, value)
                || value instanceof Enumerator && current instanceof Enumerator
                        && ((Enumerator) value).getValue() == ((Enumerator) current).getValue()
                        && value.getClass() == current.getClass()) {
            return result(Collections.emptyList());
        }
        return change(object, () -> descriptor.setPropertyValue(object, value));
    }

    /** Runs a change that the property descriptor executes on the command stack. */
    private String change(Object object, Runnable change) {
        Command before = domain.getCommandStack().getMostRecentCommand();
        try {
            change.run();
        } catch (RuntimeException e) {
            return error(ModelLoader.message(e));
        }
        if (domain.getCommandStack().getMostRecentCommand() == before) {
            return error("The value could not be set.");
        }
        return result(Collections.emptyList());
    }

    // ---------------------------------------------------------------- saving

    /**
     * The files to save: [{name, content}] or {error}. In model mode the model's XMI; in
     * metamodel mode the Ecore XMI and the Emfatic source. Afterwards the editor is no longer dirty.
     */
    public String save() {
        Json json = new Json().beginObject();
        json.key("files").beginArray();
        List<String> problems = new ArrayList<>();
        try {
            if (mode == Mode.MODEL) {
                json.beginObject().prop("name", baseFileName(fileName)).prop("content", ModelLoader.save(resource))
                    .prop("type", "application/xml").endObject();
            } else {
                // Save the Ecore under its .ecore name even if it was opened from Emfatic
                json.beginObject().prop("name", ModelLoader.ecoreName(fileName))
                    .prop("content", ModelLoader.save(resource)).prop("type", "application/xml").endObject();
                // Write the Emfatic text completely before adding it, so a failure leaves valid JSON
                String unnamed = ModelLoader.unnamedElement(resource);
                if (unnamed != null) {
                    problems.add("Could not write the metamodel as Emfatic: " + unnamed + " has no name.");
                } else {
                    try {
                        String emfatic = ModelLoader.toEmfatic(resource);
                        json.beginObject().prop("name", ModelLoader.emfaticName(fileName))
                            .prop("content", emfatic).prop("type", "text/plain").endObject();
                    } catch (RuntimeException e) {
                        problems.add("Could not write the metamodel as Emfatic: " + ModelLoader.message(e));
                    }
                }
            }
        } catch (Exception e) {
            return error("Could not save: " + ModelLoader.message(e));
        }
        json.endArray();
        json.prop("problems", problems);
        ((BasicCommandStack) domain.getCommandStack()).saveIsDone();
        json.key("state");
        state(json);
        return json.endObject().toString();
    }

    private static String baseFileName(String name) {
        int slash = Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\'));
        String base = name.substring(slash + 1);
        int query = base.indexOf('?');
        return query >= 0 ? base.substring(0, query) : base;
    }

    /** All EPackages of the metamodel, for tests. */
    public List<EPackage> metamodelPackages() {
        List<EPackage> result = new ArrayList<>();
        for (EObject o : metamodel.getContents()) {
            result.add((EPackage) o);
        }
        return result;
    }
}
