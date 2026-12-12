package emfeditor.core;

import java.util.List;

import org.eclipse.emf.common.command.Command;
import org.eclipse.emf.common.command.UnexecutableCommand;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.EReference;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.edit.command.DragAndDropFeedback;

/**
 * Dropping objects before, after or onto others. Before and after put them next to the target, in the target's
 * containment list ({@link InsertDrop}); onto puts them into a containment feature of the target
 * ({@link FeatureDropCommand}), the one the user chose if there are several.
 */
final class DragDrop {

    private final EditorSession session;

    DragDrop(EditorSession session) {
        this.session = session;
    }

    /** The features of the target that the objects could be dropped into: {features: [{name, label}]}. */
    String dropFeatures(String targetKey, List<String> keys) {
        Json json = new Json().beginObject();
        Containment.write(json, "features",
                Containment.features(session.domain, session.ids.get(targetKey), session.objects(keys)));
        return json.endObject().toString();
    }

    /** Whether the objects can be dropped there. */
    boolean canDrop(String targetKey, String where, boolean copy, List<String> keys) {
        Command command = command(targetKey, where, copy, keys, null);
        boolean result = command != null && command.canExecute();
        if (command != null) {
            command.dispose();
        }
        return result;
    }

    /** Drops the objects before, on or after the target; on it, into the named feature if one is given. */
    String drop(String targetKey, String where, boolean copy, List<String> keys, String featureName) {
        Command command = command(targetKey, where, copy, keys, featureName);
        return command == null ? EditorSession.error("Nothing to drop.") : session.execute(command);
    }

    /** The command for dropping the objects before, on or after the target; on it, into the named feature if given. */
    private Command command(String targetKey, String where, boolean copy, List<String> keys, String featureName) {
        Object target = session.ids.get(targetKey);
        List<Object> dragged = session.objects(keys);
        if (target == null || dragged.isEmpty()) {
            return null;
        }
        if (target instanceof InheritedFeature || InheritedFeature.any(dragged)) {
            return UnexecutableCommand.INSTANCE;
        }
        for (Object o : dragged) {
            if (o instanceof Resource) {
                return UnexecutableCommand.INSTANCE;
            }
        }
        boolean metamodel = session.getMode() == EditorSession.Mode.METAMODEL;
        String place = where == null ? "on" : where;
        if (!"on".equals(place)) {
            if (target instanceof Resource) {
                return UnexecutableCommand.INSTANCE;
            }
            // Only packages at the top level of a metamodel
            if (metamodel && target instanceof EObject && ((EObject) target).eContainer() == null
                    && !allPackages(dragged)) {
                return UnexecutableCommand.INSTANCE;
            }
            return InsertDrop.create(session.domain, target, "after".equals(place), copy, dragged);
        }
        // Only the operation asked for: EMF would otherwise fall back to another, e.g. copy when a move is impossible
        int operation = copy ? DragAndDropFeedback.DROP_COPY : DragAndDropFeedback.DROP_MOVE;
        Object feature = null;
        if (target instanceof EObject) {
            // Into the chosen feature, or the only one that can hold the objects (the page asks if there are several)
            feature = Containment.feature(target, featureName);
            if (feature == null) {
                List<EReference> features = Containment.features(session.domain, target, dragged);
                if (features.isEmpty()) {
                    return UnexecutableCommand.INSTANCE;
                }
                feature = features.get(0);
            }
        } else if (target instanceof Resource && metamodel && !allPackages(dragged)) {
            // Only packages at the top level of a metamodel
            return UnexecutableCommand.INSTANCE;
        }
        return new FeatureDropCommand(session.domain, target, feature, operation, dragged);
    }

    private static boolean allPackages(List<Object> objects) {
        for (Object o : objects) {
            if (!(o instanceof EPackage)) {
                return false;
            }
        }
        return true;
    }
}
