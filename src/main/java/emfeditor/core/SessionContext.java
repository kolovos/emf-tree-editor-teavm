package emfeditor.core;

import java.util.HashMap;
import java.util.Map;

import org.eclipse.emf.ecore.EcorePackage;
import org.eclipse.emf.ecore.provider.EcoreItemProviderAdapterFactory;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.emf.edit.provider.ComposedAdapterFactory;
import org.eclipse.emf.edit.provider.ReflectiveItemProviderAdapterFactory;
import org.eclipse.emf.edit.provider.resource.ResourceItemProviderAdapterFactory;

/**
 * The editing infrastructure shared by every way of opening a session: item providers (Ecore's for metamodels,
 * the reflective ones for everything else), the editing domain and its resource set.
 */
final class SessionContext {

    final ComposedAdapterFactory adapterFactory = new ComposedAdapterFactory();
    final Map<Resource, Boolean> readOnly = new HashMap<>();
    final SessionDomain domain;
    final ResourceSet resourceSet;

    SessionContext() {
        adapterFactory.addAdapterFactory(new ResourceItemProviderAdapterFactory());
        adapterFactory.addAdapterFactory(new EcoreItemProviderAdapterFactory());
        adapterFactory.addAdapterFactory(new ReflectiveItemProviderAdapterFactory());
        SessionResourceSet resources = new SessionResourceSet();
        domain = new SessionDomain(adapterFactory, resources, readOnly);
        resources.domain = domain;
        resourceSet = resources;
        ModelLoader.configure(resourceSet);
        resourceSet.getPackageRegistry().put(EcorePackage.eNS_URI, EcorePackage.eINSTANCE);
    }

    /** Makes the metamodel visible (e.g. as reference choices) but not changeable. */
    void protect(Resource metamodel) {
        readOnly.put(metamodel, Boolean.TRUE);
    }
}
