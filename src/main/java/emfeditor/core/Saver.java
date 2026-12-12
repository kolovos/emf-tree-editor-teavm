package emfeditor.core;

import java.util.ArrayList;
import java.util.List;

import org.eclipse.emf.common.command.BasicCommandStack;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.resource.Resource;

/**
 * Saving: each resource being edited as XMI, and a metamodel also as Emfatic. The page downloads the files;
 * afterwards the session has no unsaved changes.
 */
final class Saver {

    private final EditorSession session;

    Saver(EditorSession session) {
        this.session = session;
    }

    /**
     * The files to save: {files: [{name, uri, content, type, modified}], problems, state} or {error}. A model is
     * saved as XMI, a metamodel as Ecore XMI and as Emfatic. References to other resources are written relative to
     * the resource's URI. Files are named after the last segment of their resource's URI; modified says whether the
     * resource changed since it was opened or last saved.
     */
    String save() {
        Json json = new Json().beginObject();
        json.key("files").beginArray();
        List<String> problems = new ArrayList<>();
        List<Resource> roots = session.roots();
        try {
            for (Resource resource : roots) {
                save(json, resource, problems);
            }
        } catch (Exception e) {
            return EditorSession.error("Could not save: " + ModelLoader.message(e));
        }
        json.endArray();
        json.prop("problems", problems);
        ((BasicCommandStack) session.domain.getCommandStack()).saveIsDone();
        for (Resource resource : roots) {
            resource.setModified(false);
        }
        json.key("state");
        session.state(json);
        return json.endObject().toString();
    }

    /**
     * The XMI of a resource, as {@link #save} would write it, or of an object's resource with the object's lines:
     * {ok, name, uri, content, firstLine, lastLine} or {ok: false, error}. The lines count from 1, and are 0 for a
     * resource or an object that could not be found in the XMI. A metamodel's XMI is its Ecore. The resource's
     * modified flag is kept, so viewing does not count as saving.
     */
    String xmi(Object item) {
        // An inherited feature: the feature, in its own class
        Object object = InheritedFeature.unwrap(item);
        Resource resource = object instanceof Resource ? (Resource) object
            : object instanceof EObject ? ((EObject) object).eResource() : null;
        boolean metamodel = resource != null && session.metamodelResources().contains(resource);
        if (resource == null || !metamodel && !session.roots().contains(resource)) {
            return EditorSession.error("Choose a resource or an element to view its XMI.");
        }
        String name = Labels.resourceName(resource);
        boolean modified = resource.isModified();
        String content;
        try {
            content = ModelLoader.save(resource);
        } catch (Exception e) {
            return EditorSession.error("Could not write " + name + " as XMI: " + ModelLoader.message(e));
        } finally {
            resource.setModified(modified);
        }
        int[] lines = object instanceof EObject ? XmiLocator.lines(content, (EObject) object) : null;
        return new Json().beginObject().prop("ok", true)
            .prop("name", metamodel ? ModelLoader.ecoreName(name) : baseFileName(name))
            .prop("uri", String.valueOf(resource.getURI())).prop("content", content)
            .prop("firstLine", lines == null ? 0 : lines[0]).prop("lastLine", lines == null ? 0 : lines[1])
            .endObject().toString();
    }

    private void save(Json json, Resource resource, List<String> problems) throws Exception {
        String name = Labels.resourceName(resource);
        String uri = String.valueOf(resource.getURI());
        boolean modified = resource.isModified();
        if (session.getMode() == EditorSession.Mode.MODEL) {
            json.beginObject().prop("name", baseFileName(name)).prop("uri", uri)
                .prop("content", ModelLoader.save(resource)).prop("type", "application/xml")
                .prop("modified", modified).endObject();
            return;
        }
        // Save the Ecore under its .ecore name even if it was opened from Emfatic
        json.beginObject().prop("name", ModelLoader.ecoreName(name)).prop("uri", uri)
            .prop("content", ModelLoader.save(resource)).prop("type", "application/xml")
            .prop("modified", modified).endObject();
        // Write the Emfatic text completely before adding it, so a failure leaves valid JSON
        String unnamed = ModelLoader.unnamedElement(resource);
        if (unnamed != null) {
            problems.add("Could not write " + name + " as Emfatic: " + unnamed + " has no name.");
            return;
        }
        try {
            String emfatic = ModelLoader.toEmfatic(resource);
            json.beginObject().prop("name", ModelLoader.emfaticName(name)).prop("uri", uri)
                .prop("content", emfatic).prop("type", "text/plain").prop("modified", modified).endObject();
        } catch (RuntimeException e) {
            problems.add("Could not write " + name + " as Emfatic: " + ModelLoader.message(e));
        }
    }

    private static String baseFileName(String name) {
        int slash = Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\'));
        String base = name.substring(slash + 1);
        int query = base.indexOf('?');
        return query >= 0 ? base.substring(0, query) : base;
    }
}
