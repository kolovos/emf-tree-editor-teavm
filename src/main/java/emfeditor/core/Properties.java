package emfeditor.core;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;

import org.eclipse.emf.common.command.Command;
import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.common.util.Enumerator;
import org.eclipse.emf.ecore.EAttribute;
import org.eclipse.emf.ecore.EClassifier;
import org.eclipse.emf.ecore.EDataType;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EStructuralFeature;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.emf.edit.provider.IItemLabelProvider;
import org.eclipse.emf.edit.provider.IItemPropertyDescriptor;
import org.eclipse.emf.edit.provider.IItemPropertySource;

/**
 * The properties view: the item providers' property descriptors, as EMF's property sheet shows them, and changes
 * to their values, which the descriptors make with commands, so they can be undone.
 */
final class Properties {

    /** The id of a resource's URI row. */
    private static final int URI_ID = 0;

    private final EditorSession session;

    Properties(EditorSession session) {
        this.session = session;
    }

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
    String properties(String key) {
        Object item = session.ids.get(key);
        Json json = new Json().beginObject();
        if (item == null) {
            return json.key("rows").beginArray().endArray().endObject().toString();
        }
        // An inherited feature shows the feature's properties, which can only be changed in its own class
        Object object = InheritedFeature.unwrap(item);
        boolean inherited = item instanceof InheritedFeature;
        json.prop("title", session.text(object)).prop("icon", Labels.image(session.delegator.getImage(object)));
        json.key("rows").beginArray();
        if (object instanceof Resource) {
            resourceRows(json, (Resource) object);
            return json.endArray().endObject().toString();
        }
        List<IItemPropertyDescriptor> descriptors = descriptors(object);
        for (int i = 0; i < descriptors.size(); i++) {
            IItemPropertyDescriptor descriptor = descriptors.get(i);
            json.beginObject()
                .prop("id", i)
                .prop("name", descriptor.getDisplayName(object))
                .prop("category", descriptor.getCategory(object))
                .prop("description", descriptor.getDescription(object));
            property(json, object, descriptor, inherited);
            json.endObject();
        }
        json.endArray();
        return json.endObject().toString();
    }

    /** The URI of a resource being edited ({@link #URI_ID}), and what it is. */
    private void resourceRows(Json json, Resource resource) {
        boolean editable = session.roots().contains(resource);
        json.beginObject()
            .prop("id", URI_ID)
            .prop("name", "URI")
            .prop("category", (String) null)
            .prop("description", "Where the file belongs, e.g. file:/home/me/models/library.xmi or "
                    + "platform:/resource/project/library.xmi. References to other resources are saved as paths "
                    + "relative to it.")
            .prop("display", String.valueOf(resource.getURI()))
            .prop("editable", editable);
        if (editable) {
            json.prop("kind", "text").prop("multiLine", false).prop("value", String.valueOf(resource.getURI()));
        } else {
            json.prop("kind", "readonly");
        }
        json.endObject();
        String kind = session.metamodelResources().contains(resource) ? "Metamodel" : "Model";
        json.beginObject()
            .prop("id", URI_ID + 1)
            .prop("name", "Kind")
            .prop("category", (String) null)
            .prop("description", (String) null)
            .prop("display", kind)
            .prop("editable", false)
            .prop("kind", "readonly")
            .endObject();
    }

    /** Sets a resource's URI, with a command. */
    private String setUri(Resource resource, String text) {
        if (!session.roots().contains(resource)) {
            return EditorSession.error("This property cannot be changed.");
        }
        URI uri;
        try {
            uri = ModelLoader.uri(text);
        } catch (EditorException e) {
            return EditorSession.error(e.getProblems().get(0));
        }
        if (uri.isRelative() || !uri.isHierarchical()) {
            return EditorSession.error("Enter an absolute URI, such as file:/models/" + Labels.resourceName(resource)
                    + ", so that references between resources can be saved as relative paths.");
        }
        if (uri.equals(resource.getURI())) {
            return session.result(Collections.emptyList());
        }
        for (Resource other : session.resourceSet.getResources()) {
            if (other != resource && uri.equals(other.getURI())) {
                return EditorSession.error("Another resource has the URI " + uri + ".");
            }
        }
        return session.execute(new SetUriCommand(resource, uri, session.roots()));
    }

    private List<IItemPropertyDescriptor> descriptors(Object object) {
        List<IItemPropertyDescriptor> descriptors = session.delegator.getPropertyDescriptors(object);
        return descriptors == null ? Collections.emptyList() : descriptors;
    }

    private void property(Json json, Object object, IItemPropertyDescriptor descriptor, boolean readOnly) {
        Object value = value(object, descriptor);
        IItemLabelProvider labels = descriptor.getLabelProvider(object);
        String display = displayText(object, descriptor, value, labels);
        json.prop("display", display);
        Object feature = descriptor.getFeature(object);
        boolean editable = !readOnly && canSet(object, descriptor);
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
                .prop("icon", choice == null ? null : Labels.image(session.delegator.getImage(choice)))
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

    /** Whether a property can be changed: not in a read-only resource, such as a metamodel shown beside models. */
    private boolean canSet(Object object, IItemPropertyDescriptor descriptor) {
        return descriptor.canSetProperty(object) && !isReadOnly(object);
    }

    private boolean isReadOnly(Object object) {
        return object instanceof EObject && ((EObject) object).eResource() != null
                && session.domain.isReadOnly(((EObject) object).eResource());
    }

    private IItemPropertyDescriptor descriptor(Object object, int id) {
        List<IItemPropertyDescriptor> descriptors = descriptors(object);
        return id >= 0 && id < descriptors.size() ? descriptors.get(id) : null;
    }

    /** Sets a single-valued text property, converting the text to the attribute's data type. */
    String setText(String key, int id, String text) {
        Object object = session.ids.get(key);
        if (object instanceof Resource && id == URI_ID) {
            return setUri((Resource) object, text);
        }
        IItemPropertyDescriptor descriptor = object == null ? null : descriptor(object, id);
        if (descriptor == null || !canSet(object, descriptor)) {
            return EditorSession.error("This property cannot be changed.");
        }
        Object value;
        try {
            value = fromText(descriptor.getFeature(object), text);
        } catch (RuntimeException e) {
            return EditorSession.error("'" + text + "' is not a valid value: " + ModelLoader.message(e));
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

    String setBoolean(String key, int id, boolean value) {
        Object object = session.ids.get(key);
        IItemPropertyDescriptor descriptor = object == null ? null : descriptor(object, id);
        if (descriptor == null || !canSet(object, descriptor)) {
            return EditorSession.error("This property cannot be changed.");
        }
        return set(object, descriptor, value);
    }

    /** Sets a single-valued property to one of its choices (-1 for none). */
    String setChoice(String key, int id, int choice) {
        Object object = session.ids.get(key);
        IItemPropertyDescriptor descriptor = object == null ? null : descriptor(object, id);
        List<Object> choices = descriptor == null ? null : choices(object, descriptor);
        if (choices == null || !canSet(object, descriptor) || choice >= choices.size()) {
            return EditorSession.error("This property cannot be changed.");
        }
        return set(object, descriptor, choice < 0 ? null : choices.get(choice));
    }

    /**
     * Sets a many-valued property: to the choices with the indices given for a property with
     * choices, or else to data values converted from the texts given.
     */
    String setList(String key, int id, List<String> items) {
        Object object = session.ids.get(key);
        IItemPropertyDescriptor descriptor = object == null ? null : descriptor(object, id);
        if (descriptor == null || !canSet(object, descriptor) || !descriptor.isMany(object)) {
            return EditorSession.error("This property cannot be changed.");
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
            return EditorSession.error("Invalid value: " + ModelLoader.message(e));
        }
        if (feature instanceof EStructuralFeature && ((EStructuralFeature) feature).isUnique()) {
            values = new ArrayList<>(new LinkedHashSet<>(values));
        }
        return set(object, descriptor, values);
    }

    /** Restores a property's default value (EMF's "Restore Default Value"). */
    String reset(String key, int id) {
        Object object = session.ids.get(key);
        if (object instanceof Resource && id == URI_ID) {
            return setUri((Resource) object, String.valueOf(session.openedUri((Resource) object)));
        }
        IItemPropertyDescriptor descriptor = object == null ? null : descriptor(object, id);
        if (descriptor == null || !canSet(object, descriptor)) {
            return EditorSession.error("This property cannot be changed.");
        }
        return change(object, () -> descriptor.resetPropertyValue(object));
    }

    private String set(Object object, IItemPropertyDescriptor descriptor, Object value) {
        Object current = value(object, descriptor);
        if (current instanceof Collection && value instanceof Collection) {
            if (new ArrayList<>((Collection<?>) current).equals(value)) {
                return session.result(Collections.emptyList());
            }
        } else if (Objects.equals(current, value)
                || value instanceof Enumerator && current instanceof Enumerator
                        && ((Enumerator) value).getValue() == ((Enumerator) current).getValue()
                        && value.getClass() == current.getClass()) {
            return session.result(Collections.emptyList());
        }
        return change(object, () -> descriptor.setPropertyValue(object, value));
    }

    /** Runs a change that the property descriptor executes on the command stack. */
    private String change(Object object, Runnable change) {
        Command before = session.domain.getCommandStack().getMostRecentCommand();
        try {
            change.run();
        } catch (RuntimeException e) {
            return EditorSession.error(ModelLoader.message(e));
        }
        if (session.domain.getCommandStack().getMostRecentCommand() == before) {
            return EditorSession.error("The value could not be set.");
        }
        return session.result(Collections.emptyList());
    }
}
