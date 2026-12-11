package emfeditor.core;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import org.eclipse.emf.common.command.Command;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EReference;
import org.eclipse.emf.edit.command.AddCommand;
import org.eclipse.emf.edit.domain.EditingDomain;

/** The containment features that objects can be put into, by pasting or dropping them onto an owner. */
final class Containment {

    private Containment() {
    }

    /**
     * The features of the owner that could each hold all the objects as its children, i.e. where a drop onto it or
     * a paste into it could put them. When there are several, the page asks which one.
     */
    static List<EReference> features(EditingDomain domain, Object owner, Collection<?> objects) {
        List<EReference> result = new ArrayList<>();
        if (!(owner instanceof EObject) || objects == null || objects.isEmpty()) {
            return result;
        }
        for (EReference reference : ((EObject) owner).eClass().getEAllContainments()) {
            if (!reference.isMany() || !reference.isChangeable() || reference.isDerived()) {
                continue;
            }
            boolean fits = true;
            for (Object o : objects) {
                fits &= reference.getEReferenceType().isInstance(o);
            }
            if (!fits) {
                continue;
            }
            Command add = AddCommand.create(domain, owner, reference, objects);
            if (add.canExecute()) {
                result.add(reference);
            }
            add.dispose();
        }
        return result;
    }

    /** The owner's feature with the name, or null if no name is given. */
    static Object feature(Object owner, String name) {
        return name == null || name.isEmpty() || !(owner instanceof EObject)
                ? null : ((EObject) owner).eClass().getEStructuralFeature(name);
    }

    /** Writes the features as [{name, label}]: name identifies the feature, label is how EMF.Edit shows it. */
    static void write(Json json, String key, List<EReference> features) {
        json.key(key).beginArray();
        for (EReference feature : features) {
            json.beginObject().prop("name", feature.getName()).prop("label", Labels.featureText(feature)).endObject();
        }
        json.endArray();
    }
}
