package emfeditor.core;

import java.util.List;
import java.util.MissingResourceException;

import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EStructuralFeature;
import org.eclipse.emf.ecore.EcorePackage;
import org.eclipse.emf.ecore.provider.EcoreEditPlugin;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.edit.provider.ComposedImage;
import org.eclipse.emf.edit.provider.ReflectiveItemProvider;

/** How EMF.Edit shows types, features and images, as text for the page. */
final class Labels {

    private static final ReflectiveItemProvider FORMATTER = new ReflectiveItemProvider(null);

    private Labels() {
    }

    /** A resource's name: the last segment of its URI, e.g. library.xmi, or the whole URI if it has no path. */
    static String resourceName(Resource resource) {
        URI uri = resource.getURI();
        if (uri == null) {
            return "";
        }
        String last = uri.lastSegment();
        return last == null || last.isEmpty() ? uri.toString() : URI.decode(last);
    }

    /** The type's name as EMF's reflective editor shows it, e.g. "Element", "EClass", "EData Type". */
    static String typeText(EClass eClass) {
        return format(eClass.getName());
    }

    /**
     * A feature's name as EMF.Edit shows it: Ecore's own strings for Ecore's features (e.g. "EStructural Features"),
     * otherwise the reflective editor's formatting of the name (e.g. "First Elements" for firstElements).
     */
    static String featureText(EStructuralFeature feature) {
        EClass owner = feature.getEContainingClass();
        if (owner != null && owner.getEPackage() == EcorePackage.eINSTANCE) {
            try {
                return EcoreEditPlugin.INSTANCE.getString("_UI_" + owner.getName() + "_" + feature.getName() + "_feature");
            } catch (MissingResourceException e) {
                // Fall back to formatting the name
            }
        }
        return format(feature.getName());
    }

    /** A name split into capitalised words, as the reflective item provider formats names. */
    private static String format(String name) {
        String text = name == null ? "" : name;
        return FORMATTER.format(text.isEmpty() ? text : text.substring(0, 1).toUpperCase() + text.substring(1), ' ');
    }

    /**
     * The page-relative path of an item provider image, or null. In the browser, EMF's images are
     * paths of the form icons/&lt;plugin id&gt;/&lt;path&gt;, to which the build copies them; on the JVM
     * they are URLs into EMF's jars, which are mapped to the same paths. A fragment, such as
     * the #Book of the reflective item provider's Item.gif#Book, names a class, which the page
     * uses to tint the icon as EMF does.
     */
    static String image(Object image) {
        if (image instanceof ComposedImage) {
            List<Object> images = ((ComposedImage) image).getImages();
            return images.isEmpty() ? null : image(images.get(0));
        }
        if (image == null) {
            return null;
        }
        String path = image.toString();
        int icons = path.indexOf("!/icons/");
        if (path.startsWith("jar:") && icons > 0) {
            String jar = path.substring(0, icons);
            String[] segments = jar.split("/");
            // .../<artifact id>/<version>/<artifact id>-<version>.jar
            path = "icons/" + segments[segments.length - 3] + "/" + path.substring(icons + "!/icons/".length());
        }
        return path;
    }
}
