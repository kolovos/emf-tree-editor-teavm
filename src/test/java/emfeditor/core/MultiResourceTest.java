package emfeditor.core;

import static emfeditor.core.EditorSessionTest.list;
import static emfeditor.core.EditorSessionTest.resource;
import static emfeditor.core.EditorSessionTest.values;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.resource.Resource;
import org.junit.jupiter.api.Test;

import emfeditor.core.EditorSession.Source;

/** Sessions with several models or metamodels, and references between them. */
class MultiResourceTest {

    static final String A = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
            + "<library:Library xmi:version=\"2.0\" xmlns:xmi=\"http://www.omg.org/XMI\" "
            + "xmlns:library=\"http://example.org/library\" name=\"A\">\n"
            + "  <writers name=\"W\"/>\n"
            + "</library:Library>\n";

    static final String B = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
            + "<library:Library xmi:version=\"2.0\" xmlns:xmi=\"http://www.omg.org/XMI\" "
            + "xmlns:library=\"http://example.org/library\" name=\"B\">\n"
            + "  <books title=\"T\" authors=\"../a.xmi#//@writers.0\"/>\n"
            + "</library:Library>\n";

    static List<Source> metamodel() throws Exception {
        return Collections.singletonList(new Source("library.ecore", "file:/m/library.ecore", resource("library.ecore")));
    }

    static EditorSession both() throws Exception {
        return EditorSession.open(metamodel(), Arrays.asList(
                new Source("a.xmi", "file:/m/a.xmi", A), new Source("b.xmi", "file:/m/sub/b.xmi", B)));
    }

    static String content(String saved, int index) {
        return values(saved, "content").get(index).replace("\\n", "\n").replace("\\\"", "\"");
    }

    @Test
    void resolvesAndSavesReferencesRelativeToUris() throws Exception {
        EditorSession session = both();
        List<Resource> roots = session.getResources();
        assertEquals(2, roots.size());
        EObject writer = list(roots.get(0).getContents().get(0), "writers").get(0);
        EObject book = list(roots.get(1).getContents().get(0), "books").get(0);
        assertSame(writer, list(book, "authors").get(0));
        assertFalse(session.info().contains("Unresolved"), session.info());

        // Both resources are top-level nodes, named after their URIs
        String info = session.info();
        assertEquals(Arrays.asList("a.xmi", "b.xmi"), values(info.substring(info.indexOf("\"roots\"")), "title"));
        assertTrue(info.contains("\"uri\":\"file:/m/sub/b.xmi\""), info);

        String saved = session.save();
        assertEquals(Arrays.asList("a.xmi", "b.xmi"), values(saved, "name"));
        assertTrue(content(saved, 1).contains("../a.xmi#//@writers.0"), content(saved, 1));

        // Moving b next to a changes the relative path; the URI is a property of the resource, and can be undone
        String key = session.key(roots.get(1));
        String props = session.properties(key);
        assertTrue(props.contains("\"name\":\"URI\"") && props.contains("\"value\":\"file:/m/sub/b.xmi\""), props);
        String set = session.setText(key, 0, "file:/m/b.xmi");
        assertTrue(set.contains("\"ok\":true"), set);
        assertTrue(session.state().contains("\"dirty\":true"));
        saved = session.save();
        assertTrue(content(saved, 1).contains("\"a.xmi#//@writers.0\""), content(saved, 1));
        session.undo();
        assertEquals("file:/m/sub/b.xmi", roots.get(1).getURI().toString());

        // Relative and duplicate URIs are refused; Restore Default Value restores the URI it was opened with
        assertTrue(session.setText(key, 0, "b.xmi").contains("\"ok\":false"));
        assertTrue(session.setText(key, 0, "file:/m/a.xmi").contains("\"ok\":false"));
        session.setText(key, 0, "file:/elsewhere/b.xmi");
        session.reset(key, 0);
        assertEquals("file:/m/sub/b.xmi", roots.get(1).getURI().toString());
    }

    @Test
    void showsTheXmiOfAResource() throws Exception {
        EditorSession session = both();
        Resource b = session.getResources().get(1);
        String key = session.key(b);
        session.setText(key, 0, "file:/m/b.xmi");
        String xmi = session.xmi(key);
        assertTrue(xmi.contains("\"ok\":true") && xmi.contains("\"name\":\"b.xmi\"")
                && xmi.contains("\"uri\":\"file:/m/b.xmi\""), xmi);
        // References are written relative to the resource's current URI, and viewing is not saving
        assertTrue(content(xmi, 0).contains("\"a.xmi#//@writers.0\""), content(xmi, 0));
        assertTrue(b.isModified());
        assertTrue(session.state().contains("\"dirty\":true"));

        assertTrue(xmi.contains("\"firstLine\":0"), xmi);

        // An element's XMI is its resource's, with the element's lines (EMF wraps the root's attributes, and writes
        // the reference to the other document as a nested element)
        EObject book = list(b.getContents().get(0), "books").get(0);
        String bookXmi = session.xmi(session.key(book));
        assertEquals(content(xmi, 0), content(bookXmi, 0));
        assertTrue(bookXmi.contains("\"firstLine\":4,\"lastLine\":6"), bookXmi);
        String rootXmi = session.xmi(session.key(b.getContents().get(0)));
        assertTrue(rootXmi.contains("\"firstLine\":2,\"lastLine\":7"), rootXmi);
    }

    @Test
    void showsTheMetamodelsReadOnly() throws Exception {
        EditorSession session = both();
        String roots = session.metamodelRoots();
        assertEquals(Collections.singletonList("library.ecore"), values(roots, "title"));
        Resource metamodel = (Resource) session.object(values(roots, "key").get(0));
        assertTrue(session.children(session.key(metamodel)).contains("\"title\":\"library\""),
                session.children(session.key(metamodel)));

        // From a model element to its class
        EObject book = list(session.getResources().get(1).getContents().get(0), "books").get(0);
        String bookKey = session.key(book);
        assertTrue(session.menu(Collections.singletonList(bookKey)).contains("\"canGoToType\":true"));
        String typePath = session.typePath(bookKey);
        assertTrue(typePath.contains("\"ok\":true"), typePath);
        EClass bookClass = book.eClass();
        assertTrue(typePath.startsWith("{\"ok\":true,\"path\":[\"" + session.key(metamodel) + "\""), typePath);
        assertTrue(typePath.endsWith("\"" + session.key(bookClass) + "\"]}"), typePath);
        assertTrue(session.typePath(session.key(metamodel)).contains("\"ok\":false"));

        // The metamodel's properties are shown but cannot be changed, and it has XMI
        String classKey = session.key(bookClass);
        String props = session.properties(classKey);
        assertTrue(props.contains("\"name\":\"Name\"") && !props.contains("\"editable\":true"), props);
        assertTrue(session.setText(classKey, 0, "Volume").contains("\"ok\":false"));
        assertEquals("Book", bookClass.getName());
        assertTrue(session.properties(session.key(metamodel)).contains("\"editable\":false"));
        String xmi = session.xmi(classKey);
        assertTrue(xmi.contains("\"name\":\"library.ecore\"") && !xmi.contains("\"firstLine\":0"), xmi);

        // Editing metamodels: they are the roots
        EditorSession metamodels = EditorSession.open(metamodel(), Collections.<Source>emptyList());
        assertEquals("[]", metamodels.metamodelRoots());
    }

    @Test
    void showsInheritedFeatures() throws Exception {
        EditorSession session = EditorSession.open(metamodel(), Collections.<Source>emptyList());
        EPackage library = (EPackage) session.getResource().getContents().get(0);
        EClass writer = (EClass) library.getEClassifier("Writer");
        String writerKey = session.key(writer);
        // Writer declares books and inherits name from NamedElement
        assertFalse(session.children(writerKey).contains("inheritedFrom"));
        session.setShowInherited(true);
        String children = session.children(writerKey);
        assertTrue(children.contains("\"inheritedFrom\":\"NamedElement\""), children);
        List<String> keys = values(children, "key");
        String inherited = keys.get(keys.size() - 1);
        assertEquals(keys, values(session.children(writerKey), "key"), "inherited items keep their keys");

        // Shown read-only, and they cannot be changed, moved, copied or deleted
        String props = session.properties(inherited);
        assertTrue(props.contains("\"display\":\"name\"") && !props.contains("\"editable\":true"), props);
        assertTrue(session.setText(inherited, 0, "title").contains("\"ok\":false"));
        String menu = session.menu(Collections.singletonList(inherited));
        assertTrue(menu.contains("\"canDelete\":false") && menu.contains("\"canCopy\":false")
                && menu.contains("\"canViewXmi\":true"), menu);
        assertTrue(session.delete(Collections.singletonList(inherited)).contains("\"ok\":false"));
        assertFalse(session.canDrop(session.key(library), "on", false, Collections.singletonList(inherited)));
        assertTrue(session.xmi(inherited).contains("\"ok\":true"));
        EClass named = (EClass) library.getEClassifier("NamedElement");
        assertEquals(1, named.getEStructuralFeatures().size());

        // Hidden again
        session.setShowInherited(false);
        assertFalse(session.children(writerKey).contains("inheritedFrom"));
    }

    @Test
    void locatesElementsInXmi() throws Exception {
        EditorSession session = EditorSession.open(metamodel(), Collections.singletonList(new Source("a.xmi",
                "file:/m/a.xmi", "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                + "<library:Library xmi:version=\"2.0\" xmlns:xmi=\"http://www.omg.org/XMI\" "
                + "xmlns:library=\"http://example.org/library\" name=\"A\">\n"
                + "  <writers name=\"W1\"/>\n"
                + "  <writers name=\"W&gt;2\"/>\n"
                + "  <books title=\"T1\" authors=\"//@writers.0\"/>\n"
                + "  <books title=\"T2\" authors=\"//@writers.1\"/>\n"
                + "</library:Library>\n")));
        EObject library = session.getResource().getContents().get(0);
        String xml = content(session.xmi(session.key(library)), 0);
        String[] lines = xml.split("\n");
        for (String feature : Arrays.asList("writers", "books")) {
            for (EObject o : list(library, feature)) {
                int[] found = XmiLocator.lines(xml, o);
                String line = lines[found[0] - 1];
                assertEquals(found[0], found[1]);
                assertTrue(line.trim().startsWith("<" + feature + " "), line);
                Object value = o.eGet(o.eClass().getEStructuralFeature(feature.equals("books") ? "title" : "name"));
                assertTrue(line.contains(String.valueOf(value)), line);
            }
        }
    }

    @Test
    void reportsUnresolvedReferences() throws Exception {
        EditorSession session = EditorSession.open(metamodel(),
                Collections.singletonList(new Source("b.xmi", "file:/m/sub/b.xmi", B)));
        assertTrue(session.info().contains("Unresolved reference to file:/m/a.xmi#//@writers.0"), session.info());

        // Adding the missing file resolves the reference
        String added = session.addFiles(Collections.<Source>emptyList(),
                Collections.singletonList(new Source("a.xmi", "file:/m/a.xmi", A)));
        assertTrue(added.contains("\"ok\":true") && added.contains("\"warnings\":[]"), added);
        assertEquals(2, session.getResources().size());
        EObject book = list(session.getResource().getContents().get(0), "books").get(0);
        EObject author = list(book, "authors").get(0);
        assertFalse(author.eIsProxy());
        assertSame(session.getResources().get(1), author.eResource());
    }

    @Test
    void addsAndRemovesResources() throws Exception {
        EditorSession session = both();
        String added = session.addNew();
        assertTrue(added.contains("\"ok\":true"), added);
        List<Resource> roots = session.getResources();
        assertEquals(3, roots.size());
        assertEquals("file:/m/model.xmi", roots.get(2).getURI().toString());
        session.addNew();
        assertEquals("file:/m/model2.xmi", session.getResources().get(3).getURI().toString());

        // New objects go into the resource they are created in
        String rootKey = session.key(roots.get(2));
        String menu = session.menu(Collections.singletonList(rootKey));
        session.createChild(EditorSessionTest.action(menu, "newChild", "Library"), false);
        assertEquals(1, roots.get(2).getContents().size());

        session.undo();
        session.undo();
        session.undo();
        assertEquals(2, session.getResources().size());

        // Removing a resource is undoable; the last one cannot be removed
        String b = session.key(session.getResources().get(1));
        assertTrue(session.menu(Collections.singletonList(b)).contains("\"canDelete\":true"));
        assertTrue(session.delete(Collections.singletonList(b)).contains("\"ok\":true"));
        assertEquals(1, session.getResources().size());
        String a = session.key(session.getResource());
        assertTrue(session.menu(Collections.singletonList(a)).contains("\"canDelete\":false"));
        assertTrue(session.delete(Collections.singletonList(a)).contains("\"ok\":false"));
        session.undo();
        assertEquals(2, session.getResources().size());
    }

    @Test
    void movesObjectsBetweenResources() throws Exception {
        EditorSession session = both();
        Resource a = session.getResources().get(0);
        Resource b = session.getResources().get(1);
        EObject book = list(b.getContents().get(0), "books").get(0);
        String result = session.drop(session.key(a.getContents().get(0)), "on", false,
                Collections.singletonList(session.key(book)), "books");
        assertTrue(result.contains("\"ok\":true"), result);
        assertSame(a, book.eResource());
        assertTrue(a.isModified() && b.isModified());
        // Only modified resources need saving, but all are offered
        assertEquals(2, values(session.save(), "name").size());
    }

    @Test
    void locatesElementsInEachResource() throws Exception {
        EditorSession session = both();
        EObject book = list(session.getResources().get(1).getContents().get(0), "books").get(0);
        String fragment = session.fragment(session.key(book));
        assertTrue(fragment.contains("\"fragment\":\"b.xmi#//@books.0\""), fragment);
        String found = session.locate("b.xmi#//@books.0");
        assertTrue(found.contains(session.key(book)), found);
        assertTrue(session.locate("//@writers.0").contains("\"ok\":true"));
    }

    @Test
    void editsSeveralMetamodels() throws Exception {
        String base = "package base;\n\nclass Named {\n  attr String name;\n}\n";
        String ext = "@namespace(uri=\"http://example.org/ext\", prefix=\"ext\")\npackage ext;\n\nimport \"base.ecore\";\n\n"
                + "class Person extends base.Named {\n}\n";
        EditorSession session = EditorSession.open(Arrays.asList(
                new Source("ext.emf", "file:/mm/ext.emf", ext),
                new Source("base.emf", "file:/mm/base.emf", base.replace("package base;",
                        "@namespace(uri=\"http://example.org/base\", prefix=\"base\")\npackage base;"))),
                Collections.<Source>emptyList());
        assertEquals(EditorSession.Mode.METAMODEL, session.getMode());
        List<Resource> roots = session.getResources();
        assertEquals(2, roots.size());
        // ext imports base, so base is loaded first
        assertEquals("file:/mm/base.ecore", roots.get(0).getURI().toString());
        EPackage extPackage = (EPackage) roots.get(1).getContents().get(0);
        EClass person = (EClass) extPackage.getEClassifier("Person");
        assertEquals("Named", person.getESuperTypes().get(0).getName());
        String saved = session.save();
        assertEquals(Arrays.asList("base.ecore", "base.emf", "ext.ecore", "ext.emf"), values(saved, "name"));
        assertTrue(content(saved, 2).contains("base.ecore#//Named"), content(saved, 2));
    }

}
