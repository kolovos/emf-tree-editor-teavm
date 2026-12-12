package emfeditor.core;

import java.util.List;

import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EStructuralFeature;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.edit.provider.ITreeItemContentProvider;

/** The tree's items: the resource and the objects in it, with their labels, icons and children. */
final class TreeNodes {

    private final EditorSession session;

    TreeNodes(EditorSession session) {
        this.session = session;
    }

    /** The children of a tree node, as an array of nodes. */
    String children(String key) {
        Json json = new Json().beginArray();
        Object object = session.ids.get(key);
        if (object == session.resourceSet) {
            for (Resource resource : session.roots()) {
                node(json, resource);
            }
        } else if (object != null) {
            for (Object child : session.domain.getChildren(object)) {
                node(json, child);
            }
            if (session.showInherited && object instanceof EClass) {
                for (InheritedFeature inherited : session.inheritedFeatures((EClass) object)) {
                    node(json, inherited);
                }
            }
        }
        return json.endArray().toString();
    }

    /** The resources being edited, as an array of nodes. */
    void roots(Json json) {
        json.beginArray();
        for (Resource resource : session.roots()) {
            node(json, resource);
        }
        json.endArray();
    }

    /**
     * A node: {key, title, icon, type, name, feature, lazy}. Type and name are the label's parts, feature is the
     * containing feature, and lazy says whether the node has children. A resource has its URI as uri.
     */
    void node(Json json, Object item) {
        // An inherited feature is shown as the feature, marked with the class it comes from, and has no children
        Object object = InheritedFeature.unwrap(item);
        String title = session.text(object);
        json.beginObject()
            .prop("key", session.ids.key(item))
            .prop("title", title)
            .prop("icon", Labels.image(session.delegator.getImage(object)));
        if (item instanceof InheritedFeature) {
            json.prop("inheritedFrom", ((InheritedFeature) item).feature.getEContainingClass().getName());
        }
        // The type and the rest of the label separately, so the page can show or hide the type. EMF's reflective
        // labels are "<type> <label>" (e.g. "Element a", or just "Element" with no label); Ecore's leave it out.
        String type = object instanceof EObject ? Labels.typeText(((EObject) object).eClass()) : null;
        if (type != null) {
            String name = title.equals(type) ? "" : title.startsWith(type + " ") ? title.substring(type.length() + 1) : title;
            json.prop("type", type).prop("name", name);
        }
        if (object instanceof Resource) {
            json.prop("uri", String.valueOf(((Resource) object).getURI()));
        }
        EStructuralFeature containing = object instanceof EObject ? ((EObject) object).eContainingFeature() : null;
        if (containing != null) {
            json.prop("feature", Labels.featureText(containing));
        }
        ITreeItemContentProvider provider = (ITreeItemContentProvider) session.adapterFactory.adapt(object,
                ITreeItemContentProvider.class);
        boolean inheritsFeatures = session.showInherited && object instanceof EClass
                && !session.inheritedFeatures((EClass) object).isEmpty();
        if (!(item instanceof InheritedFeature)
                && (provider != null && provider.hasChildren(object) || inheritsFeatures)) {
            json.prop("lazy", true);
        }
        json.endObject();
    }

    /**
     * The URI fragment that identifies an object in its resource, e.g. //@books.1 in XMI, //Book/title in Ecore, or
     * the object's ID if it has one: {fragment}. In any resource but the first, the fragment is preceded by the
     * resource's name and #, e.g. other.xmi#//@books.1. The fragment is null for resources and other tree items.
     */
    String fragment(String key) {
        Object object = session.ids.get(key);
        String fragment = null;
        List<Resource> roots = session.roots();
        if (object instanceof EObject && roots.contains(((EObject) object).eResource())) {
            Resource resource = ((EObject) object).eResource();
            fragment = resource.getURIFragment((EObject) object);
            if (resource != roots.get(0)) {
                fragment = Labels.resourceName(resource) + "#" + fragment;
            }
        }
        return new Json().beginObject().prop("fragment", fragment).endObject().toString();
    }

    /**
     * Finds the object with a fragment from {@link #fragment(String)}: {path: [keys from the resource down]}, so the
     * page can reveal it, or {error}.
     */
    String locate(String fragment) {
        List<Resource> roots = session.roots();
        if (roots.isEmpty()) {
            return EditorSession.error("Nothing is open.");
        }
        Resource resource = roots.get(0);
        String local = fragment;
        int hash = fragment == null ? -1 : fragment.indexOf('#');
        if (hash > 0) {
            for (Resource r : roots) {
                if (Labels.resourceName(r).equals(fragment.substring(0, hash))) {
                    resource = r;
                    local = fragment.substring(hash + 1);
                    break;
                }
            }
        }
        EObject object = null;
        try {
            object = local == null || local.isEmpty() ? null : resource.getEObject(local);
        } catch (RuntimeException e) {
            // A malformed fragment, e.g. //@books.x
        }
        if (object == null || object.eResource() != resource) {
            return EditorSession.error("There is no element " + local + " in " + Labels.resourceName(resource) + ".");
        }
        Json json = new Json().beginObject().prop("ok", true);
        json.key("path").beginArray();
        for (String k : session.path(object)) {
            json.value(k);
        }
        return json.endArray().endObject().toString();
    }
}
