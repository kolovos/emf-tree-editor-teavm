package emfeditor.teavm;

import java.io.IOException;
import java.net.URL;
import java.security.Permission;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.MissingResourceException;

import javax.xml.datatype.DatatypeFactory;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.SAXParserFactory;

import org.eclipse.emf.common.util.DelegatingResourceLocator;
import org.osgi.framework.Bundle;

/**
 * Replacements for library and JDK methods, called in their place by {@link BrowserCompatPlugin}.
 * A replacement for an instance method takes the receiver as its first parameter.
 */
public final class Replacements {
    private Replacements() {
    }

    // ---- EMF resource locators: generated tables instead of plugin.properties and icons in jars ----

    private static final Map<String, Map<String, String>> STRINGS = new HashMap<>();

    /** DelegatingResourceLocator.doGetString(String, boolean). */
    public static String doGetString(DelegatingResourceLocator locator, String key, boolean translate) {
        String pluginClass = locator.getClass().getName();
        Map<String, String> strings = STRINGS.get(pluginClass);
        if (strings == null) {
            strings = new HashMap<>();
            String table = EmfStrings.table(pluginClass);
            if (table != null) {
                for (String entry : table.split("\u0002")) {
                    int separator = entry.indexOf('\u0001');
                    strings.put(entry.substring(0, separator), entry.substring(separator + 1));
                }
            }
            STRINGS.put(pluginClass, strings);
        }
        String result = strings.get(key);
        if (result == null) {
            throw new MissingResourceException("Missing string: " + key, pluginClass, key);
        }
        return result;
    }

    /**
     * DelegatingResourceLocator.doGetImage(String): the path of the icon, relative to the page,
     * where the build copies the icons of EMF's plugins.
     */
    public static Object doGetImage(DelegatingResourceLocator locator, String key) throws IOException {
        String plugin = EmfStrings.iconPlugin(locator.getClass().getName());
        if (plugin != null) {
            String path = key.indexOf('.') < 0 ? key + ".gif" : key;
            if (EmfStrings.icons(plugin).contains("|" + path + "|")) {
                return "icons/" + plugin + "/" + path;
            }
        }
        throw new IOException("Missing image: " + key);
    }

    // ---- JAXP: use Xerces, instead of looking up an implementation by class name ----

    /** SAXParserFactory.newInstance(). */
    public static SAXParserFactory newSAXParserFactory() {
        return new org.apache.xerces.jaxp.SAXParserFactoryImpl();
    }

    /** DocumentBuilderFactory.newInstance(). */
    public static DocumentBuilderFactory newDocumentBuilderFactory() {
        return new org.apache.xerces.jaxp.DocumentBuilderFactoryImpl();
    }

    /** DatatypeFactory.newInstance(). */
    public static DatatypeFactory newDatatypeFactory() {
        return new org.apache.xerces.jaxp.datatype.DatatypeFactoryImpl();
    }

    /**
     * Xerces' ObjectFactory.createObject(factoryId, [propertiesFilename,] fallbackClassName) and
     * newInstance(className, classLoader, doFallback): creates the component Xerces asks for by name.
     */
    public static Object newXercesObject(String factoryId, String fallbackClassName) {
        return newXercesObject(fallbackClassName);
    }

    public static Object newXercesObject(String factoryId, String propertiesFilename, String fallbackClassName) {
        return newXercesObject(fallbackClassName);
    }

    public static Object newXercesObject(String className, ClassLoader classLoader, boolean doFallback) {
        return newXercesObject(className);
    }

    private static Object newXercesObject(String className) {
        switch (className) {
            case "org.apache.xerces.parsers.XIncludeAwareParserConfiguration":
                return new org.apache.xerces.parsers.XIncludeAwareParserConfiguration();
            case "org.apache.xerces.impl.dv.dtd.DTDDVFactoryImpl":
                return new org.apache.xerces.impl.dv.dtd.DTDDVFactoryImpl();
            default:
                throw new IllegalStateException("Creating Xerces' " + className + " is not supported in the browser");
        }
    }

    /** Xerces' XMLEntityManager.getUserDir(): the base for relative system ids. */
    public static org.apache.xerces.util.URI getUserDir() {
        try {
            return new org.apache.xerces.util.URI("file:///");
        } catch (org.apache.xerces.util.URI.MalformedURIException e) {
            throw new IllegalStateException(e);
        }
    }

    // ---- Eclipse platform: not running ----

    /** Platform.isRunning(). */
    public static boolean isRunning() {
        return false;
    }

    /** Platform.getBundle(String). */
    public static Bundle getBundle(String symbolicName) {
        return null;
    }

    /** Platform.getExtensionRegistry(): EMF.Edit reads extensions only when Eclipse is running. */
    public static org.eclipse.core.runtime.IExtensionRegistry getExtensionRegistry() {
        return null;
    }

    // ---- JDK methods missing from TeaVM's class library ----

    /** ClassLoader.loadClass(String): TeaVM cannot load classes by name. */
    public static Class<?> loadClass(ClassLoader loader, String name) throws ClassNotFoundException {
        throw new ClassNotFoundException(name);
    }

    /** Class.getResource(String): there are no class path resources. */
    public static URL getResource(Class<?> cls, String name) {
        return null;
    }

    /** Locale.getScript(). */
    public static String getScript(Locale locale) {
        return "";
    }

    /** SecurityManager.checkPermission(Permission): there is no security manager. */
    public static void checkPermission(SecurityManager manager, Permission permission) {
    }

    /** SecurityManager.checkPackageAccess(String). */
    public static void checkPackageAccess(SecurityManager manager, String pkg) {
    }
}
