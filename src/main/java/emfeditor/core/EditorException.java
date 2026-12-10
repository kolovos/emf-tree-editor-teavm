package emfeditor.core;

import java.util.Collections;
import java.util.List;

/** A metamodel or model that cannot be opened, with the problems found in it. */
public class EditorException extends Exception {
    private static final long serialVersionUID = 1L;

    private final List<String> problems;

    public EditorException(List<String> problems) {
        super(String.join("\n", problems));
        this.problems = problems;
    }

    public EditorException(String problem) {
        this(Collections.singletonList(problem));
    }

    public List<String> getProblems() {
        return problems;
    }
}
