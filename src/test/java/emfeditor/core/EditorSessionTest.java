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
import org.eclipse.emf.ecore.EReference;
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
        assertTrue(e.getProblems().get(0).startsWith("bad.emf: Emfatic error"), e.getProblems().toString());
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
    void groupsAnnotationChildrenBySource() throws Exception {
        String emfatic = "@namespace(uri=\"http://example.org/a\", prefix=\"a\")\npackage a;\n"
                + "@GenModel(documentation=\"A thing\")\nclass Thing { attr String name; }\n";
        EditorSession session = EditorSession.open("a.emf", emfatic, null, null);
        EPackage pkg = (EPackage) root(session);
        String menu = session.menu(Collections.singletonList(session.key(pkg.getEClassifier("Thing"))));
        String gen = "http://www.eclipse.org/emf/2002/GenModel";
        assertTrue(menu.contains("\"label\":\"EAnnotation\",") && menu.contains("\"group\":\"EAnnotation\""), menu);
        assertTrue(menu.contains("\"label\":\"EAnnotation - " + gen + "\""), menu);

        // Creating the GenModel one presets its source
        session.createChild(action(menu, "newChild", "EAnnotation - " + gen), false);
        EClass thing = (EClass) pkg.getEClassifier("Thing");
        assertEquals(gen, thing.getEAnnotations().get(thing.getEAnnotations().size() - 1).getSource());

        // With a single annotation source there is nothing to group
        menu = session.menu(Collections.singletonList(session.key(session.getResource())));
        EditorSession plain = library();
        String plainMenu = plain.menu(Collections.singletonList(plain.key(root(plain))));
        assertFalse(plainMenu.contains("\"group\""), plainMenu);
    }

    @Test
    void dropsAndPastesIntoAChosenFeature() throws Exception {
        String emfatic = new String(java.nio.file.Files.readAllBytes(
                java.nio.file.Paths.get("src/main/webapp/examples/kitchensink.emf")), "UTF-8");
        EditorSession session = EditorSession.newModel("kitchensink.emf", emfatic);
        // Two Models, each with an Element in firstElements
        String menu = session.menu(Collections.singletonList(session.key(session.getResource())));
        session.createChild(action(menu, "newChild", "Model"), false);
        session.createChild(action(menu, "newChild", "Model"), false);
        EObject a = session.getResource().getContents().get(0);
        EObject b = session.getResource().getContents().get(1);
        EReference first = (EReference) a.eClass().getEStructuralFeature("firstElements");
        EReference second = (EReference) a.eClass().getEStructuralFeature("secondElements");
        menu = session.menu(Collections.singletonList(session.key(a)));
        session.createChild(action(menu, "newChild", "First Elements Element"), false);
        EObject element = ((List<?>) a.eGet(first)).isEmpty() ? null : (EObject) ((List<?>) a.eGet(first)).get(0);
        assertNotNull(element);

        // The tree says which feature holds each element
        String children = session.children(session.key(a));
        assertTrue(children.contains("\"feature\":\"First Elements\""), children);
        // ... and its type and label separately; an element with no name has only a type
        assertTrue(children.contains("\"type\":\"Element\",\"name\":\"\""), children);

        // Either feature of the other Model can take it
        List<String> keys = Collections.singletonList(session.key(element));
        String features = session.dropFeatures(session.key(b), keys);
        assertEquals("{\"features\":[{\"name\":\"firstElements\",\"label\":\"First Elements\"},"
                + "{\"name\":\"secondElements\",\"label\":\"Second Elements\"}]}", features);

        // Move it into b's secondElements, then undo
        String result = session.drop(session.key(b), "on", false, keys, "secondElements");
        assertTrue(result.contains("\"ok\":true"), result);
        assertEquals(Collections.singletonList(element), b.eGet(second));
        assertTrue(((List<?>) a.eGet(first)).isEmpty());
        session.undo();
        assertEquals(Collections.singletonList(element), a.eGet(first));
        assertTrue(((List<?>) b.eGet(second)).isEmpty());

        // Copy it into b's secondElements
        session.drop(session.key(b), "on", true, keys, "secondElements");
        assertEquals(1, ((List<?>) b.eGet(second)).size());
        assertEquals(1, ((List<?>) a.eGet(first)).size());

        // Paste offers both features, and pastes into the chosen one
        session.copy(keys);
        menu = session.menu(Collections.singletonList(session.key(b)));
        assertTrue(menu.contains("\"pasteFeatures\":[{\"name\":\"firstElements\",\"label\":\"First Elements\"}"), menu);
        session.paste(session.key(b), "firstElements");
        assertEquals(1, ((List<?>) b.eGet(first)).size());
    }

    /** A kitchensink Model with E1, E2 in secondElements and F1 in firstElements. */
    private static EObject[] kitchensink(EditorSession[] out) throws Exception {
        String emfatic = new String(java.nio.file.Files.readAllBytes(
                java.nio.file.Paths.get("src/main/webapp/examples/kitchensink.emf")), "UTF-8");
        EditorSession session = EditorSession.newModel("kitchensink.emf", emfatic);
        out[0] = session;
        String menu = session.menu(Collections.singletonList(session.key(session.getResource())));
        session.createChild(action(menu, "newChild", "Model"), false);
        EObject model = session.getResource().getContents().get(0);
        String[] kinds = { "Second Elements Element", "Second Elements Element", "First Elements Element" };
        String[] names = { "E1", "E2", "F1" };
        EObject[] result = new EObject[4];
        result[0] = model;
        for (int i = 0; i < 3; i++) {
            menu = session.menu(Collections.singletonList(session.key(model)));
            session.createChild(action(menu, "newChild", kinds[i]), false);
            @SuppressWarnings("unchecked")
            List<EObject> list = (List<EObject>) model.eGet(model.eClass().getEStructuralFeature(
                    kinds[i].startsWith("First") ? "firstElements" : "secondElements"));
            EObject created = list.get(list.size() - 1);
            created.eSet(created.eClass().getEStructuralFeature("name"), names[i]);
            result[i + 1] = created;
        }
        return result;
    }

    private static String names(EObject model, String feature) {
        StringBuilder result = new StringBuilder();
        for (Object o : (List<?>) model.eGet(model.eClass().getEStructuralFeature(feature))) {
            EObject e = (EObject) o;
            result.append(result.length() == 0 ? "" : ",").append(e.eGet(e.eClass().getEStructuralFeature("name")));
        }
        return result.toString();
    }

    @Test
    void reordersAndMovesBetweenFeaturesByDroppingBeforeOrAfter() throws Exception {
        EditorSession[] out = new EditorSession[1];
        EObject[] objects = kitchensink(out);
        EditorSession session = out[0];
        EObject model = objects[0], e1 = objects[1], e2 = objects[2], f1 = objects[3];
        assertEquals("F1", names(model, "firstElements"));
        assertEquals("E1,E2", names(model, "secondElements"));

        // E2 above E1: a reorder within secondElements, not a copy into firstElements
        session.drop(session.key(e1), "before", false, Collections.singletonList(session.key(e2)), null);
        assertEquals("F1", names(model, "firstElements"));
        assertEquals("E2,E1", names(model, "secondElements"));
        session.undo();
        assertEquals("E1,E2", names(model, "secondElements"));

        // E1 after E2, within the same feature
        session.drop(session.key(e2), "after", false, Collections.singletonList(session.key(e1)), null);
        assertEquals("E2,E1", names(model, "secondElements"));
        session.undo();

        // E2 above F1: moves into firstElements
        session.drop(session.key(f1), "before", false, Collections.singletonList(session.key(e2)), null);
        assertEquals("E2,F1", names(model, "firstElements"));
        assertEquals("E1", names(model, "secondElements"));
        session.undo();
        assertEquals("F1", names(model, "firstElements"));
        assertEquals("E1,E2", names(model, "secondElements"));

        // F1 after E1: moves into secondElements, between E1 and E2
        session.drop(session.key(e1), "after", false, Collections.singletonList(session.key(f1)), null);
        assertEquals("", names(model, "firstElements"));
        assertEquals("E1,F1,E2", names(model, "secondElements"));
        session.undo();

        // Both E1 and E2 above F1, keeping their order
        session.drop(session.key(f1), "before", false, Arrays.asList(session.key(e1), session.key(e2)), null);
        assertEquals("E1,E2,F1", names(model, "firstElements"));
        assertEquals("", names(model, "secondElements"));
        session.undo();

        // A copy of E1 above F1
        session.drop(session.key(f1), "before", true, Collections.singletonList(session.key(e1)), null);
        assertEquals("E1,F1", names(model, "firstElements"));
        assertEquals("E1,E2", names(model, "secondElements"));
        session.undo();
        assertEquals("F1", names(model, "firstElements"));

        // Impossible moves are refused rather than turned into copies
        assertFalse(session.canDrop(session.key(e1), "before", false, Collections.singletonList(session.key(e1))));
        assertFalse(session.canDrop(session.key(e1), "after", false, Collections.singletonList(session.key(model))));
        assertFalse(session.canDrop(session.key(e1), "on", false, Collections.singletonList(session.key(e2))));
    }

    @Test
    void movesTopLevelObjectsInAndOut() throws Exception {
        EditorSession[] out = new EditorSession[1];
        EObject[] objects = kitchensink(out);
        EditorSession session = out[0];
        EObject model = objects[0], e1 = objects[1];
        // A top-level Element next to the Model
        String menu = session.menu(Collections.singletonList(session.key(session.getResource())));
        session.createChild(action(menu, "newChild", "Element"), false);
        EObject top = session.getResource().getContents().get(1);
        List<String> keys = Collections.singletonList(session.key(top));

        // Into the Model: onto it (into a chosen feature), or next to one of its elements
        assertTrue(session.canDrop(session.key(model), "on", false, keys));
        session.drop(session.key(model), "on", false, keys, "firstElements");
        assertEquals(model, top.eContainer());
        assertEquals(1, session.getResource().getContents().size());
        session.undo();
        assertEquals(top, session.getResource().getContents().get(1));
        session.drop(session.key(e1), "before", false, keys, null);
        assertEquals(e1.eContainmentFeature(), top.eContainmentFeature());
        assertEquals("null,E1,E2", names(model, "secondElements")); // the top-level Element has no name, and is first
        session.undo();

        // Out of the Model: onto the resource, or next to the Model
        List<String> e1Key = Collections.singletonList(session.key(e1));
        session.drop(session.key(session.getResource()), "on", false, e1Key, null);
        assertEquals(e1, session.getResource().getContents().get(2));
        session.undo();
        session.drop(session.key(model), "before", false, e1Key, null);
        assertEquals(e1, session.getResource().getContents().get(0));
        session.undo();
        assertEquals(model, e1.eContainer());

        // Cut, paste and delete of top-level objects
        String topMenu = session.menu(keys);
        assertTrue(topMenu.contains("\"canCut\":true") && topMenu.contains("\"canDelete\":true"), topMenu);
        session.cut(keys);
        assertEquals(1, session.getResource().getContents().size());
        session.paste(session.key(session.getResource()), null);
        assertEquals(2, session.getResource().getContents().size());
        session.delete(Collections.singletonList(session.key(session.getResource().getContents().get(1))));
        assertEquals(1, session.getResource().getContents().size());

        // In a metamodel, only packages can be at the top level
        EditorSession metamodel = EditorSession.open("library.ecore", resource("library.ecore"), null, null);
        EPackage pkg = (EPackage) root(metamodel);
        List<String> book = Collections.singletonList(metamodel.key(pkg.getEClassifier("Book")));
        assertFalse(metamodel.canDrop(metamodel.key(metamodel.getResource()), "on", false, book));
        assertFalse(metamodel.canDrop(metamodel.key(pkg), "before", false, book));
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
        session.paste(session.key(branch), null);
        assertEquals(1, list(branch, "books").size());
    }

    @Test
    void copiesAndPastes() throws Exception {
        EditorSession session = library();
        EObject library = root(session);
        EObject book = list(library, "books").get(1);
        session.copy(Collections.singletonList(session.key(book)));
        session.paste(session.key(library), null);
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
        session.drop(session.key(branch), "on", false, keys, null);
        assertEquals(list(branch, "books").get(0), book);
        session.undo();
        assertEquals(library, book.eContainer());
        // Reorder: drop the first book after the last
        EObject last = list(library, "books").get(2);
        session.drop(session.key(last), "after", false, keys, null);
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
        assertTrue(treeChildren.contains("\"type\":\"EAttribute\",\"name\":\"label : EString\""), treeChildren);
        assertTrue(treeChildren.contains("\"feature\":\"EStructural Features\""), treeChildren);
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
