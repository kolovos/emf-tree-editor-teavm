package emfeditor.core;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import org.eclipse.emf.common.command.Command;
import org.eclipse.emf.common.command.CommandWrapper;
import org.eclipse.emf.common.command.CompoundCommand;
import org.eclipse.emf.common.command.StrictCompoundCommand;
import org.eclipse.emf.common.command.UnexecutableCommand;
import org.eclipse.emf.common.util.EList;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EReference;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.emf.edit.command.AddCommand;
import org.eclipse.emf.edit.command.CopyCommand;
import org.eclipse.emf.edit.command.DragAndDropCommand;
import org.eclipse.emf.edit.command.MoveCommand;
import org.eclipse.emf.edit.command.RemoveCommand;
import org.eclipse.emf.edit.domain.EditingDomain;

/**
 * Drops objects before or after a target object, into the list that holds the target: the containment feature of
 * its container, or the contents of its resource.
 * <p>
 * EMF's {@link DragAndDropCommand} does this with an index into the container's children, which mix all its
 * containment features, and works out the feature from the dropped objects' type rather than from where they are.
 * When a class has several containment features of the same type (e.g. firstElements and secondElements), that
 * picks the wrong feature, so reordering fails. Here the feature is always the target's, which also lets objects
 * move between features: dropping an object above one in another feature moves it into that feature.
 */
final class InsertDrop {

    private static final String LABEL = "Drag and Drop";

    private InsertDrop() {
    }

    static Command create(EditingDomain domain, Object target, boolean after, boolean copy, List<Object> dragged) {
        if (!(target instanceof EObject) || dragged.isEmpty()) {
            return UnexecutableCommand.INSTANCE;
        }
        EObject eTarget = (EObject) target;
        EObject owner = eTarget.eContainer();
        EReference feature = eTarget.eContainmentFeature();
        EList<EObject> list;
        if (owner != null) {
            if (feature == null || !feature.isMany()) {
                return UnexecutableCommand.INSTANCE;
            }
            @SuppressWarnings("unchecked")
            EList<EObject> value = (EList<EObject>) owner.eGet(feature);
            list = value;
        } else if (eTarget.eResource() != null) {
            list = eTarget.eResource().getContents();
        } else {
            return UnexecutableCommand.INSTANCE;
        }
        for (Object o : dragged) {
            // Not next to itself, and not into its own subtree
            if (!(o instanceof EObject) || o == target || EcoreUtil.isAncestor((EObject) o, eTarget)) {
                return UnexecutableCommand.INSTANCE;
            }
        }
        int index = list.indexOf(eTarget) + (after ? 1 : 0);
        if (copy) {
            return copy(domain, owner, feature, list, index, dragged);
        }
        return list.containsAll(dragged) ? reorder(domain, owner, feature, list, index, dragged)
                : move(domain, owner, feature, list, index, dragged);
    }

    /** All the objects are in the list already: move them to the index, keeping their order (as EMF does). */
    private static Command reorder(EditingDomain domain, EObject owner, EReference feature, EList<EObject> list,
            int index, List<Object> dragged) {
        List<Object> before = new ArrayList<>();
        List<Object> afterIndex = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) {
            if (dragged.contains(list.get(i))) {
                (i < index ? before : afterIndex).add(list.get(i));
            }
        }
        CompoundCommand command = new CompoundCommand(LABEL);
        // Each object moved from before the index shifts the rest down by one, so they all go to index - 1
        for (Object o : before) {
            command.append(move(domain, owner, feature, list, o, index - 1));
        }
        // Those after the index go to it in reverse order, so they end up in their original order
        for (int i = afterIndex.size() - 1; i >= 0; i--) {
            command.append(move(domain, owner, feature, list, afterIndex.get(i), index));
        }
        return command.isEmpty() ? UnexecutableCommand.INSTANCE : command;
    }

    private static Command move(EditingDomain domain, EObject owner, EReference feature, EList<EObject> list,
            Object value, int index) {
        return owner != null ? MoveCommand.create(domain, owner, feature, value, index)
                : new MoveCommand(domain, list, value, index);
    }

    /** Some objects come from elsewhere: remove them all from where they are, then add them at the index. */
    private static Command move(EditingDomain domain, EObject owner, EReference feature, EList<EObject> list,
            int index, List<Object> dragged) {
        // Removing objects that are before the index in the same list shifts it
        int shift = 0;
        for (Object o : dragged) {
            int position = list.indexOf(o);
            if (position >= 0 && position < index) {
                shift++;
            }
        }
        StrictCompoundCommand command = strict();
        command.append(RemoveCommand.create(domain, dragged));
        command.append(add(domain, owner, feature, list, dragged, index - shift));
        return command;
    }

    /** Copies the objects and adds the copies at the index. */
    private static Command copy(EditingDomain domain, EObject owner, EReference feature, EList<EObject> list,
            int index, List<Object> dragged) {
        Command copy = CopyCommand.create(domain, dragged);
        StrictCompoundCommand command = strict();
        command.append(copy);
        command.append(new CommandWrapper() {
            @Override
            protected Command createCommand() {
                return add(domain, owner, feature, list, copy.getResult(), index);
            }
        });
        return command;
    }

    /**
     * A compound command that checks whether it can execute by executing all but its last command (so that, e.g.,
     * the add can see the objects removed), and then undoes them. EMF's default leaves them executed, so merely
     * asking (as the page does on every drag over a row) would change the model, and undo would only undo the last.
     */
    private static StrictCompoundCommand strict() {
        return new StrictCompoundCommand(LABEL, (String) null) {
            {
                isPessimistic = true;
            }
        };
    }

    private static Command add(EditingDomain domain, EObject owner, EReference feature, EList<EObject> list,
            Collection<?> objects, int index) {
        return owner != null ? AddCommand.create(domain, owner, feature, objects, index)
                : new AddCommand(domain, list, objects, index);
    }
}
