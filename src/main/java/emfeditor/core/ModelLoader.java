package emfeditor.core;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.eclipse.core.runtime.NullProgressMonitor;
import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.EcoreFactory;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.emf.ecore.resource.impl.ResourceSetImpl;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.emf.ecore.xmi.XMLResource;
import org.eclipse.emf.ecore.xmi.impl.EcoreResourceFactoryImpl;
import org.eclipse.emf.ecore.xmi.impl.XMIResourceFactoryImpl;
import org.eclipse.emf.emfatic.core.generator.ecore.Builder;
import org.eclipse.emf.emfatic.core.generator.ecore.Connector;
import org.eclipse.emf.emfatic.core.generator.emfatic.Writer;
import org.eclipse.emf.emfatic.core.lang.gen.parser.EmfaticParser;
import org.eclipse.emf.emfatic.core.lang.gen.parser.ExtEmfaticParserTokenManager;
import org.eclipse.emf.emfatic.core.lang.gen.parser.ExtSimpleCharStream;
import org.eclipse.emf.emfatic.core.lang.gen.parser.ExtToken;
import org.eclipse.emf.emfatic.core.lang.gen.parser.ParseException;
import org.eclipse.emf.emfatic.core.lang.gen.parser.Token;
import org.eclipse.emf.emfatic.core.lang.gen.parser.TokenMgrError;
import org.eclipse.gymnast.runtime.core.parser.ParseContext;
import org.eclipse.gymnast.runtime.core.parser.ParseError;
import org.eclipse.gymnast.runtime.core.parser.ParseMessage;

/** Reads and writes metamodels (Ecore XMI or Emfatic) and models (XMI) held in strings. */
public final class ModelLoader {

    private static final String EMPTY_XMI = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
            + "<xmi:XMI xmi:version=\"2.0\" xmlns:xmi=\"http://www.omg.org/XMI\"/>";

    private ModelLoader() {
    }

    /** Whether a file name denotes Emfatic source rather than XMI. */
    public static boolean isEmfatic(String fileName) {
        return fileName != null && fileName.toLowerCase().endsWith(".emf");
    }

    /** The name of the Ecore file for a metamodel: tree.emf becomes tree.ecore. */
    public static String ecoreName(String fileName) {
        String base = baseName(fileName);
        return base + ".ecore";
    }

    /** The name of the Emfatic file for a metamodel: tree.ecore becomes tree.emf. */
    public static String emfaticName(String fileName) {
        return baseName(fileName) + ".emf";
    }

    private static String baseName(String fileName) {
        String name = fileName == null || fileName.isEmpty() ? "metamodel" : fileName;
        int slash = Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\'));
        name = name.substring(slash + 1);
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }

    /** Registers the resource factories used for Ecore and other XMI files in a resource set. */
    public static void configure(ResourceSet resourceSet) {
        Map<String, Object> factories = resourceSet.getResourceFactoryRegistry().getExtensionToFactoryMap();
        factories.put("ecore", new EcoreResourceFactoryImpl());
        factories.put(Resource.Factory.Registry.DEFAULT_EXTENSION, new XMIResourceFactoryImpl());
    }

    /**
     * Loads a metamodel into the resource set, as a resource with an Ecore URI: the URI given, or else the file's
     * name, with an Emfatic file's .emf extension replaced by .ecore. Emfatic source is converted to Ecore.
     */
    public static Resource loadMetamodel(ResourceSet resourceSet, String fileName, String uri, String text)
            throws EditorException {
        String name = fileName == null || fileName.isEmpty() ? "metamodel.ecore" : fileName;
        URI resourceUri = uri == null || uri.isEmpty() ? URI.createURI(ecoreName(name)) : uri(uri);
        if (isEmfatic(resourceUri.lastSegment())) {
            resourceUri = resourceUri.trimFileExtension().appendFileExtension("ecore");
        }
        Resource resource = create(resourceSet, resourceUri);
        try {
            if (isEmfatic(name)) {
                // Loaded (but empty) first, as Emfatic files that import this one only use loaded resources
                loadXml(resource, EMPTY_XMI, "metamodel");
                parseEmfatic(text, resource);
            } else {
                loadXml(resource, text, "metamodel");
            }
        } catch (EditorException e) {
            resourceSet.getResources().remove(resource);
            throw e;
        }
        List<String> problems = new ArrayList<>();
        if (resource.getContents().isEmpty()) {
            problems.add("The metamodel " + name + " is empty.");
        }
        for (EObject root : resource.getContents()) {
            if (!(root instanceof EPackage)) {
                problems.add("The metamodel " + name + " contains a " + root.eClass().getName()
                        + " at the top level, instead of an EPackage.");
            }
        }
        if (!problems.isEmpty()) {
            resourceSet.getResources().remove(resource);
            throw new EditorException(problems);
        }
        return resource;
    }

    /** Loads a metamodel with the file's name as its URI. */
    public static Resource loadMetamodel(ResourceSet resourceSet, String fileName, String text) throws EditorException {
        return loadMetamodel(resourceSet, fileName, null, text);
    }

    /** Parses a URI, reporting a malformed one as a problem. */
    public static URI uri(String text) throws EditorException {
        try {
            return URI.createURI(text.trim());
        } catch (IllegalArgumentException e) {
            throw new EditorException("'" + text + "' is not a valid URI: " + message(e));
        }
    }

    /** Creates a resource with the URI, unless the resource set already has one with it. */
    private static Resource create(ResourceSet resourceSet, URI uri) throws EditorException {
        for (Resource other : resourceSet.getResources()) {
            if (uri.equals(other.getURI())) {
                throw new EditorException("Two files have the URI " + uri + ": give one of them another URI.");
            }
        }
        return resourceSet.createResource(uri);
    }

    /** Creates a metamodel resource holding one empty EPackage named after the file. */
    public static Resource newMetamodel(ResourceSet resourceSet, URI uri) {
        Resource resource = resourceSet.createResource(uri);
        String name = baseName(URI.decode(uri.lastSegment()));
        EPackage ePackage = EcoreFactory.eINSTANCE.createEPackage();
        ePackage.setName(name);
        ePackage.setNsPrefix(name);
        ePackage.setNsURI("http://www.example.org/" + name);
        resource.getContents().add(ePackage);
        return resource;
    }

    /**
     * Describes the first named element (class, feature, package, ...) that has no name, or returns null.
     * Emfatic cannot write such elements.
     */
    public static String unnamedElement(Resource resource) {
        for (java.util.Iterator<EObject> it = resource.getAllContents(); it.hasNext();) {
            EObject o = it.next();
            if (o instanceof org.eclipse.emf.ecore.ENamedElement) {
                String name = ((org.eclipse.emf.ecore.ENamedElement) o).getName();
                if (name == null || name.isEmpty()) {
                    String where = o.eContainer() instanceof org.eclipse.emf.ecore.ENamedElement
                            ? " in " + ((org.eclipse.emf.ecore.ENamedElement) o.eContainer()).getName() : "";
                    return "An " + o.eClass().getName() + where;
                }
            }
        }
        return null;
    }

    /** Registers the metamodel's packages and subpackages in the resource set by namespace URI. */
    public static void registerPackages(ResourceSet resourceSet, Resource metamodel) {
        for (EObject root : metamodel.getContents()) {
            registerPackage(resourceSet, (EPackage) root);
        }
    }

    private static void registerPackage(ResourceSet resourceSet, EPackage ePackage) {
        if (ePackage.getNsURI() != null) {
            resourceSet.getPackageRegistry().put(ePackage.getNsURI(), ePackage);
        }
        for (EPackage sub : ePackage.getESubpackages()) {
            registerPackage(resourceSet, sub);
        }
    }

    /** Loads a model into the resource set, as a resource with the URI given, or else the file's name. */
    public static Resource loadModel(ResourceSet resourceSet, String fileName, String uri, String text)
            throws EditorException {
        String name = fileName == null || fileName.isEmpty() ? "model.xmi" : fileName;
        Resource resource = create(resourceSet, uri == null || uri.isEmpty() ? URI.createURI(name) : uri(uri));
        try {
            loadXml(resource, text, "model");
        } catch (EditorException e) {
            resourceSet.getResources().remove(resource);
            throw e;
        }
        return resource;
    }

    private static void loadXml(Resource resource, String text, String what) throws EditorException {
        Map<Object, Object> options = new HashMap<>();
        options.put(XMLResource.OPTION_DEFER_IDREF_RESOLUTION, Boolean.TRUE);
        try {
            resource.load(new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)), options);
        } catch (Exception e) {
            List<String> problems = new ArrayList<>();
            problems.add("Could not load the " + what + " " + resource.getURI() + ": " + message(e));
            addDiagnostics(problems, resource.getErrors());
            throw new EditorException(problems);
        }
        if (!resource.getErrors().isEmpty()) {
            List<String> problems = new ArrayList<>();
            addDiagnostics(problems, resource.getErrors());
            throw new EditorException(problems);
        }
    }

    private static void addDiagnostics(List<String> problems, Collection<Resource.Diagnostic> diagnostics) {
        for (Resource.Diagnostic d : diagnostics) {
            String line = d.getLine() > 0 ? " (line " + d.getLine() + ")" : "";
            String problem = d.getMessage() + line;
            if (!problems.contains(problem)) {
                problems.add(problem);
            }
        }
    }

    /** The warnings recorded while loading a resource, such as unknown features. */
    public static List<String> warnings(Resource resource) {
        List<String> warnings = new ArrayList<>();
        addDiagnostics(warnings, resource.getWarnings());
        return warnings;
    }

    static String message(Throwable e) {
        Throwable cause = e;
        while (cause.getCause() != null && cause.getCause() != cause) {
            cause = cause.getCause();
        }
        String message = cause.getMessage();
        return message == null || message.isEmpty() ? cause.getClass().getSimpleName() : message;
    }

    /**
     * Builds Ecore packages from Emfatic source into the resource, or reports the problems. A file can import the
     * other metamodels in the resource's resource set, by URI or namespace URI. (Emfatic resolves imports in a
     * resource set of its own, which finds packages only in the global registry: they are registered there while
     * the file is parsed. EmfaticParserDriver would connect the packages in yet another resource set.)
     */
    static void parseEmfatic(String text, Resource resource) throws EditorException {
        ParseContext parseContext = new ParseContext();
        try {
            EmfaticParser parser = new EmfaticParser(
                    new ExtEmfaticParserTokenManager(new ExtSimpleCharStream(new StringReader(text))));
            try {
                parseContext.setParseRoot(parser.compUnit());
            } catch (ParseException e) {
                Token token = e.currentToken;
                parseContext.addParseMessage(token instanceof ExtToken
                        ? new ParseError(e.getMessage(), ((ExtToken) token).tokenOffset,
                                token.image == null ? 0 : token.image.length())
                        : new ParseError(e.getMessage(), 1));
            } catch (TokenMgrError e) {
                parseContext.addParseMessage(new ParseError(e.getMessage(), 1));
            }
            if (!parseContext.hasErrors()) {
                NullProgressMonitor monitor = new NullProgressMonitor();
                Builder builder = new Builder();
                builder.build(parseContext, resource, monitor);
                if (!parseContext.hasErrors()) {
                    List<String> registered = registerGlobally(resource);
                    try {
                        new Connector(builder).connect(parseContext, resource, monitor);
                    } finally {
                        for (String key : registered) {
                            EPackage.Registry.INSTANCE.remove(key);
                        }
                    }
                }
            }
        } catch (Exception e) {
            throw new EditorException("Could not parse the Emfatic metamodel: " + message(e));
        }
        if (parseContext.hasErrors()) {
            List<String> problems = new ArrayList<>();
            for (ParseMessage message : parseContext.getMessages()) {
                problems.add("Emfatic error (line " + line(text, message.getOffset()) + "): " + message.getMessage());
            }
            throw new EditorException(problems);
        }
    }

    /**
     * Registers the packages of the other resources in the resource's resource set in the global package registry, by
     * their resource's URI and their namespace URI, unless those are registered already. Returns the keys added.
     */
    private static List<String> registerGlobally(Resource resource) {
        List<String> added = new ArrayList<>();
        if (resource.getResourceSet() == null) {
            return added;
        }
        for (Resource other : resource.getResourceSet().getResources()) {
            if (other == resource || other.getContents().isEmpty()
                    || !(other.getContents().get(0) instanceof EPackage)) {
                continue;
            }
            register(added, String.valueOf(other.getURI()), (EPackage) other.getContents().get(0));
            for (EObject root : other.getContents()) {
                if (root instanceof EPackage && ((EPackage) root).getNsURI() != null) {
                    register(added, ((EPackage) root).getNsURI(), (EPackage) root);
                }
            }
        }
        return added;
    }

    private static void register(List<String> added, String key, EPackage ePackage) {
        if (!EPackage.Registry.INSTANCE.containsKey(key)) {
            EPackage.Registry.INSTANCE.put(key, ePackage);
            added.add(key);
        }
    }

    private static int line(String text, int offset) {
        int line = 1;
        for (int i = 0; i < offset && i < text.length(); i++) {
            if (text.charAt(i) == '\n') {
                line++;
            }
        }
        return line;
    }

    /** Serialises a resource as XMI (or Ecore XMI for an Ecore resource). */
    public static String save(Resource resource) throws IOException {
        Map<Object, Object> options = new HashMap<>();
        options.put(XMLResource.OPTION_ENCODING, "UTF-8");
        options.put(XMLResource.OPTION_LINE_WIDTH, 80);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        resource.save(out, options);
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }

    /**
     * Writes the packages of an Ecore resource as Emfatic source. Works on a copy, as Emfatic's
     * writer nests several top-level packages into one in the resource it is given.
     */
    public static String toEmfatic(Resource ecoreResource) {
        ResourceSet resourceSet = new ResourceSetImpl();
        configure(resourceSet);
        Resource copy = resourceSet.createResource(ecoreResource.getURI());
        copy.getContents().addAll(EcoreUtil.copyAll(ecoreResource.getContents()));
        return new Writer().write(copy, new NullProgressMonitor(), null);
    }
}
