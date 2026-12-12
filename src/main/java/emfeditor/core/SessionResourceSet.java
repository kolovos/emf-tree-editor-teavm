package emfeditor.core;

import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.impl.ResourceSetImpl;
import org.eclipse.emf.edit.domain.EditingDomain;
import org.eclipse.emf.edit.domain.IEditingDomainProvider;

/**
 * The session's resource set, which never loads resources on demand: the page has no file system, so every file is
 * loaded up front, and a reference to a resource that is not open stays an unresolved proxy instead of creating an
 * empty resource that failed to load.
 */
final class SessionResourceSet extends ResourceSetImpl implements IEditingDomainProvider {

    /** The domain, which EMF.Edit finds through the resource set, e.g. when a property is set. */
    EditingDomain domain;

    @Override
    public EditingDomain getEditingDomain() {
        return domain;
    }

    @Override
    public Resource getResource(URI uri, boolean loadOnDemand) {
        return super.getResource(uri, false);
    }
}
