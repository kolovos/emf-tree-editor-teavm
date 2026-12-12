package emfeditor.core;

import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EStructuralFeature;

/**
 * A feature that a class inherits, shown under the class when inherited features are shown. It is a tree item of
 * its own, so the feature can be under each of its subclasses as well as its own class, and cannot be changed
 * there: its properties are shown read-only, and it cannot be moved, copied or deleted.
 */
final class InheritedFeature {

    /** The class that inherits the feature. */
    final EClass inheritor;
    final EStructuralFeature feature;

    InheritedFeature(EClass inheritor, EStructuralFeature feature) {
        this.inheritor = inheritor;
        this.feature = feature;
    }

    /** The feature for an inherited feature, otherwise the object itself. */
    static Object unwrap(Object object) {
        return object instanceof InheritedFeature ? ((InheritedFeature) object).feature : object;
    }

    /** Whether any of the objects is an inherited feature. */
    static boolean any(Iterable<?> objects) {
        for (Object o : objects) {
            if (o instanceof InheritedFeature) {
                return true;
            }
        }
        return false;
    }
}
