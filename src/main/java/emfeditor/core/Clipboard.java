package emfeditor.core;

import java.util.List;

import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.edit.command.CopyToClipboardCommand;
import org.eclipse.emf.edit.command.CutToClipboardCommand;
import org.eclipse.emf.edit.command.PasteFromClipboardCommand;

/** Cut, copy and paste, with the editing domain's clipboard. */
final class Clipboard {

    private final EditorSession session;

    Clipboard(EditorSession session) {
        this.session = session;
    }

    String cut(List<String> keys) {
        List<Object> objects = session.objects(keys);
        return hasResource(objects) ? EditorSession.error("Resources cannot be cut.")
                : session.execute(CutToClipboardCommand.create(session.domain, objects));
    }

    String copy(List<String> keys) {
        List<Object> objects = session.objects(keys);
        return hasResource(objects) ? EditorSession.error("Resources cannot be copied.")
                : session.execute(CopyToClipboardCommand.create(session.domain, objects));
    }

    private static boolean hasResource(List<Object> objects) {
        for (Object o : objects) {
            if (o instanceof Resource || o instanceof InheritedFeature) {
                return true;
            }
        }
        return false;
    }

    /** Pastes into the object: into the named feature of it, or if that is null, the first that accepts the objects. */
    String paste(String key, String featureName) {
        Object owner = session.ids.get(key);
        if (owner instanceof InheritedFeature) {
            return EditorSession.error("Nothing can be pasted into an inherited feature.");
        }
        return session.execute(PasteFromClipboardCommand.create(session.domain, owner,
                Containment.feature(owner, featureName)));
    }
}
