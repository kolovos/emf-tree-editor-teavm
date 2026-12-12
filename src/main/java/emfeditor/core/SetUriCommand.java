package emfeditor.core;

import java.util.Collection;
import java.util.Collections;
import java.util.List;

import org.eclipse.emf.common.command.AbstractCommand;
import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.resource.Resource;

/**
 * Changes the URI of a resource. References between resources are saved relative to the URIs of the resources, so
 * every resource that is open may save differently afterwards and is marked as modified.
 */
final class SetUriCommand extends AbstractCommand {

    private final Resource resource;
    private final URI uri;
    private final List<Resource> roots;
    private URI previous;

    SetUriCommand(Resource resource, URI uri, List<Resource> roots) {
        super("Set URI", "Sets the URI of " + resource.getURI());
        this.resource = resource;
        this.uri = uri;
        this.roots = roots;
    }

    @Override
    protected boolean prepare() {
        if (uri.equals(resource.getURI())) {
            return false;
        }
        for (Resource other : resource.getResourceSet().getResources()) {
            if (other != resource && uri.equals(other.getURI())) {
                return false;
            }
        }
        return true;
    }

    @Override
    public void execute() {
        previous = resource.getURI();
        resource.setURI(uri);
        markModified();
    }

    @Override
    public void undo() {
        resource.setURI(previous);
        markModified();
    }

    @Override
    public void redo() {
        execute();
    }

    private void markModified() {
        for (Resource root : roots) {
            root.setModified(true);
        }
    }

    @Override
    public Collection<?> getAffectedObjects() {
        return Collections.singletonList(resource);
    }
}
