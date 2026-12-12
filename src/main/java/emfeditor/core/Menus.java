package emfeditor.core;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;

import org.eclipse.emf.common.command.Command;
import org.eclipse.emf.common.util.EList;
import org.eclipse.emf.ecore.EAnnotation;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EcorePackage;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.emf.edit.command.AddCommand;
import org.eclipse.emf.edit.command.CommandActionDelegate;
import org.eclipse.emf.edit.command.CommandParameter;
import org.eclipse.emf.edit.command.CopyToClipboardCommand;
import org.eclipse.emf.edit.command.CreateChildCommand;
import org.eclipse.emf.edit.command.CutToClipboardCommand;
import org.eclipse.emf.edit.command.DeleteCommand;
import org.eclipse.emf.edit.command.PasteFromClipboardCommand;
import org.eclipse.emf.edit.domain.AdapterFactoryEditingDomain;

/**
 * The context menu: what can be done with the selection, and New Child / New Sibling, whose actions are the
 * item providers' child descriptors (or, at the top level, the classes that can be instantiated there).
 */
final class Menus {

    private final EditorSession session;

    /** The child descriptors offered by the last {@link #menu(List)}, for {@link #createChild(int, boolean)}. */
    private final List<Object> childDescriptors = new ArrayList<>();
    private final List<Object> siblingDescriptors = new ArrayList<>();
    private Object childOwner;
    private Object siblingOf;

    Menus(EditorSession session) {
        this.session = session;
    }

    /**
     * What can be done with the selected objects: {newChild: [action], newSibling: [action],
     * canCut, canCopy, canPaste, pasteFeatures, canDelete, resources, canGoToType, canViewXmi, state}, where an action is {index, label, icon,
     * group}, and resources says whether the selection is resources, which Delete removes from the session.
     */
    String menu(List<String> keys) {
        AdapterFactoryEditingDomain domain = session.domain;
        List<Object> selection = session.objects(keys);
        childDescriptors.clear();
        siblingDescriptors.clear();
        childOwner = null;
        siblingOf = null;

        Json json = new Json().beginObject();
        json.key("newChild").beginArray();
        if (selection.size() == 1 && !(selection.get(0) instanceof InheritedFeature)) {
            childOwner = selection.get(0);
            if (childOwner instanceof Resource) {
                addRootActions(json, childDescriptors);
            } else {
                addChildActions(json, childOwner, domain.getNewChildDescriptors(childOwner, null), selection,
                        childDescriptors);
            }
        }
        json.endArray();
        json.key("newSibling").beginArray();
        if (selection.size() == 1 && !(selection.get(0) instanceof Resource)
                && !(selection.get(0) instanceof InheritedFeature)) {
            siblingOf = selection.get(0);
            Object parent = domain.getParent(siblingOf);
            if (parent instanceof Resource) {
                addRootActions(json, siblingDescriptors);
            } else if (parent != null) {
                addChildActions(json, parent, domain.getNewChildDescriptors(null, siblingOf), selection,
                        siblingDescriptors);
            }
        }
        json.endArray();
        boolean resources = !selection.isEmpty();
        for (Object o : selection) {
            resources &= o instanceof Resource;
        }
        boolean editable = !selection.isEmpty() && !resources;
        for (Object o : selection) {
            editable &= !(o instanceof Resource) && !(o instanceof InheritedFeature);
        }
        json.prop("canCut", editable && CutToClipboardCommand.create(domain, selection).canExecute());
        json.prop("canCopy", editable && CopyToClipboardCommand.create(domain, selection).canExecute());
        boolean canPaste = selection.size() == 1 && !(selection.get(0) instanceof InheritedFeature)
                && domain.getClipboard() != null
                && !domain.getClipboard().isEmpty()
                && PasteFromClipboardCommand.create(domain, selection.get(0), null).canExecute();
        json.prop("canPaste", canPaste);
        // Where the clipboard's objects can go, when there is a choice
        Containment.write(json, "pasteFeatures", canPaste
                ? Containment.features(domain, selection.get(0), domain.getClipboard()) : new ArrayList<>());
        json.prop("canDelete", resources ? session.canRemove(selection)
                : editable && DeleteCommand.create(domain, selection).canExecute());
        json.prop("resources", resources);
        json.prop("canGoToType", selection.size() == 1 && session.getMode() == EditorSession.Mode.MODEL
                && selection.get(0) instanceof EObject
                && session.metamodelResources().contains(((EObject) selection.get(0)).eClass().eResource()));
        json.prop("canViewXmi", selection.size() == 1
                && (selection.get(0) instanceof Resource || selection.get(0) instanceof EObject
                    || selection.get(0) instanceof InheritedFeature));
        json.key("state");
        session.state(json);
        return json.endObject().toString();
    }

    /** Actions for creating objects at the top level of a resource, one per class. */
    private void addRootActions(Json json, List<Object> store) {
        for (EClass eClass : rootClasses()) {
            store.add(eClass);
            json.beginObject()
                .prop("index", store.size() - 1)
                .prop("label", eClass.getName())
                .prop("icon", Labels.image(session.delegator.getImage(eClass)))
                .endObject();
        }
    }

    private void addChildActions(Json json, Object owner, Collection<?> descriptors, List<Object> selection,
            List<Object> store) {
        List<String[]> actions = new ArrayList<>(); // {index, label, icon, annotation source or null}
        int annotations = 0;
        for (Object descriptor : descriptors) {
            Command command = CreateChildCommand.create(session.domain, owner, descriptor, selection);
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
            actions.add(new String[] { String.valueOf(store.size() - 1), label, Labels.image(icon),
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
        if (session.getMode() == EditorSession.Mode.METAMODEL) {
            result.add(EcorePackage.Literals.EPACKAGE);
            return result;
        }
        for (Resource metamodel : session.metamodelResources()) {
            for (Iterator<EObject> i = metamodel.getAllContents(); i.hasNext(); ) {
                EObject o = i.next();
                if (o instanceof EClass) {
                    EClass eClass = (EClass) o;
                    if (!eClass.isAbstract() && !eClass.isInterface()
                            && !"java.util.Map$Entry".equals(eClass.getInstanceClassName())) {
                        result.add(eClass);
                    }
                }
            }
        }
        return result;
    }

    /** Creates a child (or sibling) from the last menu's descriptor with the index. */
    String createChild(int index, boolean sibling) {
        List<Object> descriptors = sibling ? siblingDescriptors : childDescriptors;
        if (index < 0 || index >= descriptors.size()) {
            return EditorSession.error("That action is no longer available.");
        }
        AdapterFactoryEditingDomain domain = session.domain;
        Object descriptor = descriptors.get(index);
        Object anchor = sibling ? siblingOf : childOwner;
        Command command;
        if (descriptor instanceof EClass) {
            EObject root = EcoreUtil.create((EClass) descriptor);
            Resource resource = anchor instanceof Resource ? (Resource) anchor : ((EObject) anchor).eResource();
            if (resource == null) {
                return EditorSession.error("That action is no longer available.");
            }
            EList<EObject> contents = resource.getContents();
            int position = sibling ? contents.indexOf(anchor) + 1 : contents.size();
            command = new AddCommand(domain, contents, Collections.singleton(root), position);
        } else if (sibling) {
            command = CreateChildCommand.create(domain, domain.getParent(anchor), descriptor,
                    Collections.singletonList(anchor));
        } else {
            command = CreateChildCommand.create(domain, anchor, descriptor, Collections.singletonList(anchor));
        }
        return session.execute(command);
    }
}
