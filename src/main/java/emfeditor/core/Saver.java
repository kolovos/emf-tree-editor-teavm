package emfeditor.core;

import java.util.ArrayList;
import java.util.List;

import org.eclipse.emf.common.command.BasicCommandStack;

/**
 * Saving: the edited resource as XMI, and a metamodel also as Emfatic. The page downloads the files; afterwards
 * the session has no unsaved changes.
 */
final class Saver {

    private final EditorSession session;

    Saver(EditorSession session) {
        this.session = session;
    }

    /**
     * The files to save: {files: [{name, content, type}], problems, state} or {error}. In model mode the model's
     * XMI; in metamodel mode the Ecore XMI and the Emfatic source.
     */
    String save() {
        Json json = new Json().beginObject();
        json.key("files").beginArray();
        List<String> problems = new ArrayList<>();
        try {
            if (session.getMode() == EditorSession.Mode.MODEL) {
                json.beginObject().prop("name", baseFileName(session.fileName))
                    .prop("content", ModelLoader.save(session.resource)).prop("type", "application/xml").endObject();
            } else {
                // Save the Ecore under its .ecore name even if it was opened from Emfatic
                json.beginObject().prop("name", ModelLoader.ecoreName(session.fileName))
                    .prop("content", ModelLoader.save(session.resource)).prop("type", "application/xml").endObject();
                // Write the Emfatic text completely before adding it, so a failure leaves valid JSON
                String unnamed = ModelLoader.unnamedElement(session.resource);
                if (unnamed != null) {
                    problems.add("Could not write the metamodel as Emfatic: " + unnamed + " has no name.");
                } else {
                    try {
                        String emfatic = ModelLoader.toEmfatic(session.resource);
                        json.beginObject().prop("name", ModelLoader.emfaticName(session.fileName))
                            .prop("content", emfatic).prop("type", "text/plain").endObject();
                    } catch (RuntimeException e) {
                        problems.add("Could not write the metamodel as Emfatic: " + ModelLoader.message(e));
                    }
                }
            }
        } catch (Exception e) {
            return EditorSession.error("Could not save: " + ModelLoader.message(e));
        }
        json.endArray();
        json.prop("problems", problems);
        ((BasicCommandStack) session.domain.getCommandStack()).saveIsDone();
        json.key("state");
        session.state(json);
        return json.endObject().toString();
    }

    private static String baseFileName(String name) {
        int slash = Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\'));
        String base = name.substring(slash + 1);
        int query = base.indexOf('?');
        return query >= 0 ? base.substring(0, query) : base;
    }
}
