package emfeditor.core;

import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EStructuralFeature;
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
        if (object != null) {
            for (Object child : session.domain.getChildren(object)) {
                node(json, child);
            }
        }
        return json.endArray().toString();
    }

    /**
     * A node: {key, title, icon, type, name, feature, lazy}. Type and name are the label's parts, feature is the
     * containing feature, and lazy says whether the node has children.
     */
    void node(Json json, Object object) {
        String title = session.text(object);
        json.beginObject()
            .prop("key", session.ids.key(object))
            .prop("title", title)
            .prop("icon", Labels.image(session.delegator.getImage(object)));
        // The type and the rest of the label separately, so the page can show or hide the type. EMF's reflective
        // labels are "<type> <label>" (e.g. "Element a", or just "Element" with no label); Ecore's leave it out.
        String type = object instanceof EObject ? Labels.typeText(((EObject) object).eClass()) : null;
        if (type != null) {
            String name = title.equals(type) ? "" : title.startsWith(type + " ") ? title.substring(type.length() + 1) : title;
            json.prop("type", type).prop("name", name);
        }
        EStructuralFeature containing = object instanceof EObject ? ((EObject) object).eContainingFeature() : null;
        if (containing != null) {
            json.prop("feature", Labels.featureText(containing));
        }
        ITreeItemContentProvider provider = (ITreeItemContentProvider) session.adapterFactory.adapt(object,
                ITreeItemContentProvider.class);
        if (provider != null && provider.hasChildren(object)) {
            json.prop("lazy", true);
        }
        json.endObject();
    }

    /**
     * The URI fragment that identifies an object in the edited resource, e.g. //@books.1 in XMI, //Book/title
     * in Ecore, or the object's ID if it has one: {fragment}. The fragment is null for the resource itself and
     * for objects outside it.
     */
    String fragment(String key) {
        Object object = session.ids.get(key);
        String fragment = object instanceof EObject && ((EObject) object).eResource() == session.resource
                ? session.resource.getURIFragment((EObject) object) : null;
        return new Json().beginObject().prop("fragment", fragment).endObject().toString();
    }

    /**
     * Finds the object with the given URI fragment in the edited resource: {path: [keys from the root down]},
     * so the page can reveal it, or {error}.
     */
    String locate(String fragment) {
        EObject object = null;
        try {
            object = fragment == null || fragment.isEmpty() ? null : session.resource.getEObject(fragment);
        } catch (RuntimeException e) {
            // A malformed fragment, e.g. //@books.x
        }
        if (object == null || object.eResource() != session.resource) {
            return EditorSession.error("There is no element " + fragment + " in " + session.fileName + ".");
        }
        Json json = new Json().beginObject().prop("ok", true);
        json.key("path").beginArray();
        for (String k : session.path(object)) {
            json.value(k);
        }
        return json.endArray().endObject().toString();
    }
}
