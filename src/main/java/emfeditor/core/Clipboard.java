package emfeditor.core;

import java.util.List;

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
        return session.execute(CutToClipboardCommand.create(session.domain, session.objects(keys)));
    }

    String copy(List<String> keys) {
        return session.execute(CopyToClipboardCommand.create(session.domain, session.objects(keys)));
    }

    /** Pastes into the object: into the named feature of it, or if that is null, the first that accepts the objects. */
    String paste(String key, String featureName) {
        Object owner = session.ids.get(key);
        return session.execute(PasteFromClipboardCommand.create(session.domain, owner,
                Containment.feature(owner, featureName)));
    }
}
