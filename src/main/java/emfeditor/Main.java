package emfeditor;

import emfeditor.core.EditorException;
import emfeditor.core.EditorSession;
import emfeditor.core.Json;
import emfeditor.core.ModelLoader;

import org.teavm.jso.JSExport;

/**
 * Browser entry point, compiled to JavaScript by TeaVM. The page (src/main/ts, bundled into app.js) calls the exported
 * functions, which delegate to the current {@link EditorSession} and return JSON strings.
 * Lists of tree keys are passed in as JSON arrays of strings.
 */
public class Main {

    private static EditorSession session;

    public static void main(String[] args) {
        // Nothing to do on load: the page calls emfOpen() once it has the files.
    }

    /**
     * Opens a model and its metamodel, or the metamodel alone (modelText null or "") for editing.
     * Returns the session's info, or {error, problems}.
     */
    // On failure the current session is kept, so that the page can return to it
    @JSExport
    public static String emfOpen(String metamodelName, String metamodelText, String modelName, String modelText) {
        try {
            session = EditorSession.open(metamodelName, metamodelText, modelName,
                    modelText == null || modelText.isEmpty() && (modelName == null || modelName.isEmpty())
                            ? null : modelText);
            return session.info();
        } catch (EditorException e) {
            return new Json().beginObject().prop("error", "The files could not be opened.")
                    .prop("problems", e.getProblems()).endObject().toString();
        } catch (Throwable t) {
            return new Json().beginObject().prop("error", "Internal error: " + t)
                    .prop("problems", java.util.Collections.singletonList(String.valueOf(t.getMessage())))
                    .endObject().toString();
        }
    }

    /**
     * Opens a new document: a new metamodel when no metamodel is given, otherwise a new, empty model
     * conforming to the metamodel.
     */
    @JSExport
    public static String emfNew(String metamodelName, String metamodelText) {
        try {
            session = metamodelText == null || metamodelText.isEmpty()
                    ? EditorSession.newMetamodel()
                    : EditorSession.newModel(metamodelName, metamodelText);
            return session.info();
        } catch (EditorException e) {
            return new Json().beginObject().prop("error", "The metamodel could not be opened.")
                    .prop("problems", e.getProblems()).endObject().toString();
        } catch (Throwable t) {
            return new Json().beginObject().prop("error", "Internal error: " + t)
                    .prop("problems", java.util.Collections.singletonList(String.valueOf(t.getMessage())))
                    .endObject().toString();
        }
    }

    @JSExport
    public static boolean emfIsEmfatic(String fileName) {
        return ModelLoader.isEmfatic(fileName);
    }

    @JSExport
    public static String emfFragment(String key) {
        return guard(() -> session.fragment(key));
    }

    @JSExport
    public static String emfLocate(String fragment) {
        return guard(() -> session.locate(fragment));
    }

    @JSExport
    public static String emfChildren(String key) {
        return guard(() -> session.children(key));
    }

    @JSExport
    public static String emfProperties(String key) {
        return guard(() -> session.properties(key));
    }

    @JSExport
    public static String emfMenu(String keys) {
        return guard(() -> session.menu(Json.parseStringArray(keys)));
    }

    @JSExport
    public static String emfState() {
        return guard(() -> session.state());
    }

    @JSExport
    public static String emfCreateChild(int index, boolean sibling) {
        return guard(() -> session.createChild(index, sibling));
    }

    @JSExport
    public static String emfDelete(String keys) {
        return guard(() -> session.delete(Json.parseStringArray(keys)));
    }

    @JSExport
    public static String emfCut(String keys) {
        return guard(() -> session.cut(Json.parseStringArray(keys)));
    }

    @JSExport
    public static String emfCopy(String keys) {
        return guard(() -> session.copy(Json.parseStringArray(keys)));
    }

    @JSExport
    public static String emfPaste(String key, String feature) {
        return guard(() -> session.paste(key, feature));
    }

    @JSExport
    public static String emfDropFeatures(String target, String keys) {
        return guard(() -> session.dropFeatures(target, Json.parseStringArray(keys)));
    }

    @JSExport
    public static String emfUndo() {
        return guard(() -> session.undo());
    }

    @JSExport
    public static String emfRedo() {
        return guard(() -> session.redo());
    }

    @JSExport
    public static boolean emfCanDrop(String target, String where, boolean copy, String keys) {
        try {
            return session != null && session.canDrop(target, where, copy, Json.parseStringArray(keys));
        } catch (RuntimeException e) {
            return false;
        }
    }

    @JSExport
    public static String emfDrop(String target, String where, boolean copy, String keys, String feature) {
        return guard(() -> session.drop(target, where, copy, Json.parseStringArray(keys), feature));
    }

    @JSExport
    public static String emfSetText(String key, int id, String text) {
        return guard(() -> session.setText(key, id, text));
    }

    @JSExport
    public static String emfSetBoolean(String key, int id, boolean value) {
        return guard(() -> session.setBoolean(key, id, value));
    }

    @JSExport
    public static String emfSetChoice(String key, int id, int choice) {
        return guard(() -> session.setChoice(key, id, choice));
    }

    @JSExport
    public static String emfSetList(String key, int id, String items) {
        return guard(() -> session.setList(key, id, Json.parseStringArray(items)));
    }

    @JSExport
    public static String emfReset(String key, int id) {
        return guard(() -> session.reset(key, id));
    }

    @JSExport
    public static String emfSave() {
        return guard(() -> session.save());
    }

    private interface Call {
        String run();
    }

    /** Runs a call on the session, reporting a missing session or an unexpected exception as {ok: false, error}. */
    private static String guard(Call call) {
        if (session == null) {
            return new Json().beginObject().prop("ok", false).prop("error", "Nothing is open.").endObject().toString();
        }
        try {
            return call.run();
        } catch (Throwable t) {
            t.printStackTrace();
            return new Json().beginObject().prop("ok", false).prop("error", "Internal error: " + t).endObject()
                    .toString();
        }
    }
}
