package emfeditor.core;

import java.util.Collection;

import org.eclipse.emf.edit.command.AddCommand;
import org.eclipse.emf.edit.command.CopyCommand;
import org.eclipse.emf.edit.command.RemoveCommand;
import org.eclipse.emf.edit.command.DragAndDropCommand;
import org.eclipse.emf.edit.domain.EditingDomain;

/**
 * A drag-and-drop onto an object that adds the dropped objects to a given feature of it. EMF's
 * {@link DragAndDropCommand} passes no feature, so the objects go to the first feature that accepts them, which
 * is ambiguous when the owner has several (e.g. firstElements and secondElements of the same type).
 */
class FeatureDropCommand extends DragAndDropCommand {

    private final Object feature;

    FeatureDropCommand(EditingDomain domain, Object owner, Object feature, int operation, Collection<?> collection) {
        super(domain, owner, 0.5f, operation, operation, collection, false);
        this.feature = feature;
    }

    /**
     * No fallback: EMF's command tries inserting next to the owner when dropping on it fails, but its insert puts
     * objects in the wrong feature when a class has several of the same type (see {@link InsertDrop}).
     */
    @Override
    protected boolean prepareDropInsert() {
        return false;
    }

    /** As in EMF, but adding to the feature (if null, EMF's choice, e.g. a resource's contents). */
    @Override
    protected boolean prepareDropMoveOn() {
        dropCommand = AddCommand.create(domain, owner, feature, collection);
        dragCommand = RemoveCommand.create(domain, collection);
        return dragCommand.canExecute() && dropCommand.canExecute();
    }

    /** As in EMF (without the optimisation, which EMF disables), but adding to the feature. */
    @Override
    protected boolean prepareDropCopyOn() {
        dragCommand = CopyCommand.create(domain, collection);
        if (dragCommand.canExecute() && dragCommand.canUndo()) {
            dragCommand.execute();
            isDragCommandExecuted = true;
            dropCommand = AddCommand.create(domain, owner, feature, dragCommand.getResult());
        } else {
            dropCommand = org.eclipse.emf.common.command.UnexecutableCommand.INSTANCE;
        }
        return dragCommand.canExecute() && dropCommand.canExecute();
    }
}
