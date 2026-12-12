package emfeditor.core;

import java.util.ArrayList;
import java.util.List;

import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EStructuralFeature;
import org.eclipse.emf.ecore.InternalEObject;
import org.eclipse.emf.ecore.resource.Resource;

/**
 * Finds the lines of an object in the XMI of its resource. The object is found by its containment path: the
 * resource's single root is the document element (several roots are the children of xmi:XMI), and an object in a
 * containment feature at index i is the i-th child element named after the feature. XMI writes contained objects
 * so, in order; other child elements (many-valued attributes, references to other documents) have other names.
 */
final class XmiLocator {

    /** An element of the document: its qualified name, where it starts and ends, and its child elements. */
    private static final class Element {
        final String name;
        final int start;
        int end;
        final List<Element> children = new ArrayList<>();

        Element(String name, int start) {
            this.name = name;
            this.start = start;
        }

        String localName() {
            return name.substring(name.indexOf(':') + 1);
        }
    }

    private XmiLocator() {
    }

    /**
     * The first and last lines (counted from 1) of the object's element in xml, the XMI of the object's resource,
     * or null if it cannot be found there.
     */
    static int[] lines(String xml, EObject object) {
        // The path from the object up to its root in the resource
        List<EObject> path = new ArrayList<>();
        EObject root = object;
        while (root.eContainer() != null && ((InternalEObject) root).eDirectResource() == null) {
            path.add(0, root);
            root = root.eContainer();
        }
        Resource resource = root.eResource();
        if (resource == null) {
            return null;
        }
        Element document = parse(xml);
        if (document == null) {
            return null;
        }
        Element element;
        if (resource.getContents().size() == 1) {
            element = document;
        } else {
            int index = resource.getContents().indexOf(root);
            element = index >= 0 && index < document.children.size() ? document.children.get(index) : null;
        }
        for (EObject step : path) {
            if (element == null) {
                return null;
            }
            element = child(element, step);
        }
        if (element == null) {
            return null;
        }
        return new int[] {line(xml, element.start), line(xml, element.end - 1)};
    }

    /** The child element of parent for the contained object. */
    private static Element child(Element parent, EObject object) {
        EStructuralFeature feature = object.eContainingFeature();
        int index = 0;
        if (feature.isMany()) {
            index = ((List<?>) object.eContainer().eGet(feature, false)).indexOf(object);
        }
        String name = feature.getName();
        for (Element child : parent.children) {
            if (child.localName().equals(name) && index-- == 0) {
                return child;
            }
        }
        return null;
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

    /** The document element of well-formed xml, with the positions of all elements, or null. */
    private static Element parse(String xml) {
        List<Element> open = new ArrayList<>();
        Element document = null;
        int i = 0;
        int length = xml.length();
        while (i < length) {
            int lt = xml.indexOf('<', i);
            if (lt < 0) {
                break;
            }
            if (xml.startsWith("<!--", lt)) {
                i = skipPast(xml, lt, "-->");
            } else if (xml.startsWith("<![CDATA[", lt)) {
                i = skipPast(xml, lt, "]]>");
            } else if (xml.startsWith("<?", lt)) {
                i = skipPast(xml, lt, "?>");
            } else if (xml.startsWith("<!", lt)) {
                i = skipPast(xml, lt, ">");
            } else if (xml.startsWith("</", lt)) {
                i = skipPast(xml, lt, ">");
                if (open.isEmpty()) {
                    return null;
                }
                open.remove(open.size() - 1).end = i;
            } else {
                // A start tag: its name, then attributes whose quoted values may contain '>'
                int nameEnd = lt + 1;
                while (nameEnd < length && !Character.isWhitespace(xml.charAt(nameEnd))
                        && xml.charAt(nameEnd) != '>' && xml.charAt(nameEnd) != '/') {
                    nameEnd++;
                }
                Element element = new Element(xml.substring(lt + 1, nameEnd), lt);
                int j = nameEnd;
                char quote = 0;
                while (j < length) {
                    char c = xml.charAt(j);
                    if (quote != 0) {
                        if (c == quote) {
                            quote = 0;
                        }
                    } else if (c == '"' || c == '\'') {
                        quote = c;
                    } else if (c == '>') {
                        break;
                    }
                    j++;
                }
                if (j >= length) {
                    return null;
                }
                boolean empty = xml.charAt(j - 1) == '/';
                i = j + 1;
                if (open.isEmpty()) {
                    if (document != null) {
                        return null;
                    }
                    document = element;
                } else {
                    open.get(open.size() - 1).children.add(element);
                }
                if (empty) {
                    element.end = i;
                } else {
                    open.add(element);
                }
            }
        }
        return open.isEmpty() ? document : null;
    }

    private static int skipPast(String xml, int from, String end) {
        int at = xml.indexOf(end, from);
        return at < 0 ? xml.length() : at + end.length();
    }
}
