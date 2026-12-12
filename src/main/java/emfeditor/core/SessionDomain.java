package emfeditor.core;

import java.util.Collection;
import java.util.Map;

import org.eclipse.emf.common.command.BasicCommandStack;
import org.eclipse.emf.common.command.Command;
import org.eclipse.emf.common.command.UnexecutableCommand;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.emf.edit.command.AddCommand;
import org.eclipse.emf.edit.command.CommandParameter;
import org.eclipse.emf.edit.command.MoveCommand;
import org.eclipse.emf.edit.command.RemoveCommand;
import org.eclipse.emf.edit.domain.AdapterFactoryEditingDomain;
import org.eclipse.emf.edit.provider.ComposedAdapterFactory;

/**
 * EMF's editing domain, able to remove, add and move top-level objects. EMF builds those commands through the
 * item provider of the objects' parent, which for top-level objects is the resource, and the resource's item
 * provider cannot: so cutting, deleting or dragging a top-level object, or pasting or dropping onto the
 * resource, would not work. Here such commands act on the resource's contents directly.
 */
final class SessionDomain extends AdapterFactoryEditingDomain {

    /** When editing a metamodel: only packages may be at the top level. */
    boolean packagesOnly;

    SessionDomain(ComposedAdapterFactory adapterFactory, ResourceSet resourceSet, Map<Resource, Boolean> readOnly) {
        super(adapterFactory, new BasicCommandStack(), resourceSet);
        setResourceToReadOnlyMap(readOnly);
    }

    @Override
    public Command createCommand(Class<? extends Command> commandClass, CommandParameter parameter) {
        if (!(parameter.getOwner() instanceof Resource)
                || commandClass != RemoveCommand.class && commandClass != AddCommand.class
                && commandClass != MoveCommand.class) {
            return super.createCommand(commandClass, parameter);
        }
        Resource resource = (Resource) parameter.getOwner();
        if (isReadOnly(resource)) {
            return UnexecutableCommand.INSTANCE;
        }
        if (commandClass == RemoveCommand.class) {
            return new RemoveCommand(this, resource.getContents(), parameter.getCollection());
        }
        if (commandClass == MoveCommand.class) {
            return new MoveCommand(this, resource.getContents(), parameter.getValue(), parameter.getIndex());
        }
        Collection<?> objects = parameter.getCollection();
        if (objects == null || objects.isEmpty()) {
            return UnexecutableCommand.INSTANCE;
        }
        for (Object o : objects) {
            if (!(o instanceof EObject) || packagesOnly && !(o instanceof EPackage)) {
                return UnexecutableCommand.INSTANCE;
            }
        }
        return new AddCommand(this, resource.getContents(), objects, parameter.getIndex());
    }
}
