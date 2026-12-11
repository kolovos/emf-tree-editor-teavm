package emfeditor.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.eclipse.emf.ecore.EAttribute;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.EStructuralFeature;
import org.junit.jupiter.api.Test;

class EditorSessionTest {

    static String resource(String name) throws IOException {
        try (InputStream in = EditorSessionTest.class.getResourceAsStream("/" + name)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    static EditorSession library() throws Exception {
        return EditorSession.open("library.ecore", resource("library.ecore"), "library.xmi", resource("library.xmi"));
    }

    static EditorSession tree() throws Exception {
        return EditorSession.open("tree.emf", resource("tree.emf"), "tree.xmi", resource("tree.xmi"));
    }

    static EObject root(EditorSession session) {
        return session.getResource().getContents().get(0);
    }

    static Object get(EObject o, String feature) {
        return o.eGet(o.eClass().getEStructuralFeature(feature));
    }

    @SuppressWarnings("unchecked")
    static List<EObject> list(EObject o, String feature) {
        return (List<EObject>) get(o, feature);
    }

    /** The values of a key in a JSON string, in order. */
    static List<String> values(String json, String key) {
        List<String> result = new ArrayList<>();
        Matcher m = Pattern.compile("\"" + key + "\":\"((?:[^\"\\\\]|\\\\.)*)\"").matcher(json);
        while (m.find()) {
            result.add(m.group(1));
        }
        return result;
    }

    /** The index of the action with the label in a menu. */
    static int action(String menu, String list, String label) {
        String part = menu.substring(menu.indexOf("\"" + list + "\":"));
        part = part.substring(0, part.indexOf(']') + 1);
        List<String> labels = values(part, "label");
        int index = labels.indexOf(label);
        assertTrue(index >= 0, label + " not in " + labels);
        return index;
    }

    @Test
    void opensModelWithEcoreMetamodel() throws Exception {
        EditorSession session = library();
        assertEquals(EditorSession.Mode.MODEL, session.getMode());
        String info = session.info();
        assertTrue(info.contains("\"mode\":\"model\""), info);
        EObject library = root(session);
        assertEquals("City Library", get(library, "name"));
        String children = session.children(session.key(session.getResource()));
        assertTrue(children.contains("Library City Library"), children);
        String libraryChildren = session.children(session.key(library));
        assertTrue(libraryChildren.contains("Book Murder on the Orient Express"), libraryChildren);
        assertTrue(libraryChildren.contains("icons/org.eclipse.emf.edit/full/obj16/Item.gif"), libraryChildren);
    }

    @Test
    void opensModelWithEmfaticMetamodel() throws Exception {
        EditorSession session = tree();
        EObject root = root(session);
        assertEquals("root", get(root, "label"));
        assertEquals(2, list(root, "children").size());
        EObject a1 = list(list(root, "children").get(0), "children").get(0);
        assertEquals(root, get(a1, "related"));
    }

    @Test
    void reportsBadEmfatic() {
        EditorException e = assertThrows(EditorException.class,
                () -> EditorSession.open("bad.emf", "package x; class {", "m.xmi", "<x/>"));
        assertTrue(e.getProblems().get(0).startsWith("Emfatic error"), e.getProblems().toString());
    }

    @Test
    void reportsUnknownPackage() throws Exception {
        String model = "<?xml version=\"1.0\"?><x:Y xmlns:x=\"http://unknown\" xmlns:xmi=\"http://www.omg.org/XMI\" xmi:version=\"2.0\"/>";
        EditorException e = assertThrows(EditorException.class,
                () -> EditorSession.open("tree.emf", resource("tree.emf"), "m.xmi", model));
        assertTrue(e.getMessage().contains("http://unknown"), e.getMessage());
    }

    @Test
    void createsChildAndUndoes() throws Exception {
        EditorSession session = library();
        EObject library = root(session);
        String key = session.key(library);
        String menu = session.menu(Collections.singletonList(key));
        int index = action(menu, "newChild", "Writers Writer");
        String result = session.createChild(index, false);
        assertTrue(result.contains("\"ok\":true"), result);
        assertEquals(3, list(library, "writers").size());
        assertTrue(session.state().contains("\"dirty\":true"));
        // The new object is selected, with its path from the resource
        EObject writer = list(library, "writers").get(2);
        assertTrue(result.contains("\"" + session.key(writer) + "\""), result);

        session.undo();
        assertEquals(2, list(library, "writers").size());
        assertTrue(session.state().contains("\"dirty\":false"));
        session.redo();
        assertEquals(3, list(library, "writers").size());
    }

    @Test
    void createsSibling() throws Exception {
        EditorSession session = library();
        EObject library = root(session);
        EObject book = list(library, "books").get(0);
        String menu = session.menu(Collections.singletonList(session.key(book)));
        session.createChild(action(menu, "newSibling", "Books Book"), true);
        assertEquals(4, list(library, "books").size());
    }

    @Test
    void createsRootObjects() throws Exception {
        EditorSession session = library();
        String menu = session.menu(Collections.singletonList(session.key(session.getResource())));
        assertFalse(menu.contains("\"label\":\"NamedElement\""), menu);
        session.createChild(action(menu, "newChild", "Book"), false);
        assertEquals(2, session.getResource().getContents().size());
        assertEquals("Book", session.getResource().getContents().get(1).eClass().getName());
    }

    @Test
    void locatesElementsByFragment() throws Exception {
        EditorSession session = library();
        EObject library = root(session);
        EObject book = (EObject) ((List<?>) library.eGet(library.eClass().getEStructuralFeature("books"))).get(1);
        String fragment = session.fragment(session.key(book));
        assertTrue(fragment.contains("\"fragment\":\"//@books.1\""), fragment);
        String found = session.locate("//@books.1");
        assertTrue(found.contains("\"path\":[\"" + session.key(session.getResource()) + "\",\""
                + session.key(library) + "\",\"" + session.key(book) + "\"]"), found);
        assertTrue(session.locate("//@books.99").contains("\"error\":\"There is no element //@books.99"));
        assertTrue(session.locate("//@nonsense").contains("error"));
        assertTrue(session.fragment(session.key(session.getResource())).contains("\"fragment\":null"));

        // Ecore uses name-based fragments
        EditorSession metamodel = EditorSession.open("library.ecore", resource("library.ecore"), null, null);
        String title = metamodel.locate("//Book/title");
        assertTrue(title.contains("\"ok\":true"), title);
    }

    @Test
    void createsNewModel() throws Exception {
        EditorSession session = EditorSession.newModel("library.ecore", resource("library.ecore"));
        assertEquals(EditorSession.Mode.MODEL, session.getMode());
        assertTrue(session.getResource().getContents().isEmpty());
        String menu = session.menu(Collections.singletonList(session.key(session.getResource())));
        session.createChild(action(menu, "newChild", "Library"), false);
        assertEquals("Library", root(session).eClass().getName());
        String xmi = session.save();
        assertTrue(xmi.contains("model.xmi"), xmi);
        assertTrue(xmi.contains("Library"), xmi);
    }

    @Test
    void createsNewMetamodel() throws Exception {
        EditorSession session = EditorSession.newMetamodel();
        assertEquals(EditorSession.Mode.METAMODEL, session.getMode());
        EPackage pkg = (EPackage) root(session);
        assertEquals("metamodel", pkg.getName());
        String menu = session.menu(Collections.singletonList(session.key(pkg)));
        session.createChild(action(menu, "newChild", "EClass"), false);
        String unnamed = session.save();
        assertTrue(unnamed.contains("An EClass in metamodel has no name"), unnamed);
        assertTrue(unnamed.contains("\"name\":\"metamodel.ecore\""), unnamed);
        String key = session.key(pkg.getEClassifiers().get(0));
        session.setText(key, values(session.properties(key), "name").indexOf("Name"), "Thing");
        String saved = session.save();
        assertTrue(saved.contains("metamodel.ecore") && saved.contains("metamodel.emf"), saved);
        assertTrue(saved.contains("package metamodel;"), saved);
    }

    @Test
    void deletesAndRemovesReferences() throws Exception {
        EditorSession session = library();
        EObject library = root(session);
        EObject christie = list(library, "writers").get(0);
        EObject orient = list(library, "books").get(0);
        String result = session.delete(Collections.singletonList(session.key(christie)));
        assertTrue(result.contains("\"ok\":true"), result);
        assertEquals(1, list(library, "writers").size());
        assertTrue(list(orient, "authors").isEmpty());
        session.undo();
        assertEquals(christie, list(orient, "authors").get(0));
    }

    @Test
    void cutsAndPastes() throws Exception {
        EditorSession session = library();
        EObject library = root(session);
        EObject branch = list(library, "branches").get(0);
        EObject book = list(library, "books").get(2);
        session.cut(Collections.singletonList(session.key(book)));
        assertEquals(2, list(library, "books").size());
        String menu = session.menu(Collections.singletonList(session.key(branch)));
        assertTrue(menu.contains("\"canPaste\":true"), menu);
        session.paste(session.key(branch));
        assertEquals(1, list(branch, "books").size());
    }

    @Test
    void copiesAndPastes() throws Exception {
        EditorSession session = library();
        EObject library = root(session);
        EObject book = list(library, "books").get(1);
        session.copy(Collections.singletonList(session.key(book)));
        session.paste(session.key(library));
        assertEquals(4, list(library, "books").size());
        assertEquals("Death on the Nile", get(list(library, "books").get(3), "title"));
    }

    @Test
    void dragsAndDrops() throws Exception {
        EditorSession session = library();
        EObject library = root(session);
        EObject branch = list(library, "branches").get(0);
        EObject book = list(library, "books").get(0);
        List<String> keys = Collections.singletonList(session.key(book));
        assertTrue(session.canDrop(session.key(branch), "on", false, keys));
        assertFalse(session.canDrop(session.key(list(library, "writers").get(0)), "on", false, keys));
        session.drop(session.key(branch), "on", false, keys);
        assertEquals(list(branch, "books").get(0), book);
        session.undo();
        assertEquals(library, book.eContainer());
        // Reorder: drop the first book after the last
        EObject last = list(library, "books").get(2);
        session.drop(session.key(last), "after", false, keys);
        assertEquals(book, list(library, "books").get(2));
    }

    @Test
    void editsProperties() throws Exception {
        EditorSession session = library();
        EObject book = list(root(session), "books").get(0);
        String key = session.key(book);
        String props = session.properties(key);
        List<String> names = values(props, "name");
        assertTrue(names.containsAll(Arrays.asList("Title", "Pages", "Category", "Available", "Tags", "Authors", "Sequel")),
                names.toString());

        assertTrue(session.setText(key, names.indexOf("Title"), "New title").contains("\"ok\":true"));
        assertEquals("New title", get(book, "title"));
        assertTrue(session.setText(key, names.indexOf("Pages"), "300").contains("\"ok\":true"));
        assertEquals(300, get(book, "pages"));
        String bad = session.setText(key, names.indexOf("Pages"), "many");
        assertTrue(bad.contains("\"ok\":false"), bad);
        session.setBoolean(key, names.indexOf("Available"), false);
        assertEquals(false, get(book, "available"));

        // Enumeration: choose Biography
        props = session.properties(key);
        String category = props.substring(props.indexOf("\"name\":\"Category\""));
        category = category.substring(0, category.indexOf("\"selected\""));
        int biography = values(category, "label").indexOf("Biography");
        session.setChoice(key, names.indexOf("Category"), biography);
        assertEquals("Biography", get(book, "category").toString());

        // Single reference: clear the sequel
        String sequel = props.substring(props.indexOf("\"name\":\"Sequel\""));
        assertTrue(sequel.contains("\"kind\":\"choice\""), sequel);
        session.setChoice(key, names.indexOf("Sequel"), -1);
        assertEquals(null, get(book, "sequel"));

        // Multi-valued attribute
        session.setList(key, names.indexOf("Tags"), Arrays.asList("x", "y", "z"));
        assertEquals(Arrays.asList("x", "y", "z"), get(book, "tags"));

        // Each change can be undone
        session.undo();
        assertEquals(Arrays.asList("classic", "train"), get(book, "tags"));
    }

    @Test
    void cannotEditMetamodelInModelMode() throws Exception {
        EditorSession session = library();
        EPackage pkg = session.metamodelPackages().get(0);
        EClass book = (EClass) pkg.getEClassifier("Book");
        String key = session.key(book);
        String props = session.properties(key);
        assertFalse(props.contains("\"editable\":true"), props);
        assertTrue(session.setText(key, 0, "X").contains("\"ok\":false"));
        assertTrue(session.delete(Collections.singletonList(key)).contains("\"ok\":false"));
        assertEquals("Book", book.getName());
    }

    @Test
    void savesAndReloadsModel() throws Exception {
        EditorSession session = library();
        EObject library = root(session);
        String menu = session.menu(Collections.singletonList(session.key(library)));
        session.createChild(action(menu, "newChild", "Books Book"), false);
        String saved = session.save();
        assertTrue(session.state().contains("\"dirty\":false"));
        String xmi = values(saved, "content").get(0).replace("\\n", "\n").replace("\\\"", "\"");
        assertEquals("library.xmi", values(saved, "name").get(0));
        EditorSession reloaded = EditorSession.open("library.ecore", resource("library.ecore"), "library.xmi", xmi);
        // Different metamodel instances, so compare the serialisations
        assertEquals(3 + 1, list(root(reloaded), "books").size());
        assertEquals(ModelLoader.save(session.getResource()), ModelLoader.save(reloaded.getResource()));
    }

    @Test
    void editsMetamodel() throws Exception {
        EditorSession session = EditorSession.open("tree.emf", resource("tree.emf"), null, null);
        assertEquals(EditorSession.Mode.METAMODEL, session.getMode());
        EPackage pkg = (EPackage) root(session);
        EClass tree = (EClass) pkg.getEClassifier("Tree");
        String treeChildren = session.children(session.key(tree));
        assertTrue(treeChildren.contains("label : EString"), treeChildren);
        assertTrue(treeChildren.contains("icons/org.eclipse.emf.ecore.edit/full/obj16/EAttribute.gif"), treeChildren);

        // New EClass in the package, and a new EAttribute in it
        String menu = session.menu(Collections.singletonList(session.key(pkg)));
        session.createChild(action(menu, "newChild", "EClass"), false);
        EClass created = (EClass) pkg.getEClassifiers().get(1);
        String key = session.key(created);
        List<String> names = values(session.properties(key), "name");
        session.setText(key, names.indexOf("Name"), "Forest");
        menu = session.menu(Collections.singletonList(key));
        session.createChild(action(menu, "newChild", "EAttribute"), false);
        EAttribute attribute = (EAttribute) created.getEStructuralFeatures().get(0);
        String attrKey = session.key(attribute);
        String props = session.properties(attrKey);
        names = values(props, "name");
        session.setText(attrKey, names.indexOf("Name"), "size");
        String eType = props.substring(props.indexOf("\"name\":\"EType\""));
        eType = eType.substring(0, eType.indexOf("\"selected\""));
        int eInt = values(eType, "label").indexOf("EInt [int]");
        assertTrue(eInt >= 0, values(eType, "label").toString());
        session.setChoice(attrKey, names.indexOf("EType"), eInt);
        assertEquals("EInt", attribute.getEType().getName());

        String saved = session.save();
        assertEquals(Arrays.asList("tree.ecore", "tree.emf"), values(saved, "name"));
        String emfatic = values(saved, "content").get(1).replace("\\n", "\n").replace("\\t", "\t").replace("\\\"", "\"");
        assertTrue(emfatic.contains("class Forest"), emfatic);
        assertTrue(emfatic.contains("attr int size;"), emfatic);

        // The Emfatic parses back into the same structure
        EditorSession reparsed = EditorSession.open("tree.emf", emfatic, null, null);
        EPackage again = (EPackage) root(reparsed);
        EClass forest = (EClass) again.getEClassifier("Forest");
        assertNotNull(forest);
        EStructuralFeature size = forest.getEStructuralFeature("size");
        assertEquals("EInt", size.getEType().getName());

        // And the Ecore loads
        String ecore = values(saved, "content").get(0).replace("\\n", "\n").replace("\\\"", "\"");
        EditorSession fromEcore = EditorSession.open("tree.ecore", ecore, null, null);
        assertNotNull(((EPackage) root(fromEcore)).getEClassifier("Forest"));
    }
}
