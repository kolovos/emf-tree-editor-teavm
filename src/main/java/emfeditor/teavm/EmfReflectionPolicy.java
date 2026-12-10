package emfeditor.teavm;

import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;

import org.teavm.extension.introspect.IntrospectClass;
import org.teavm.extension.introspect.IntrospectMember;
import org.teavm.extension.introspect.IntrospectMethod;
import org.teavm.extension.spi.reflection.ReflectionPolicy;

/**
 * Compile-time policy telling TeaVM which classes need runtime reflection metadata.
 * EMF looks up Reference.refersTo() reflectively; nothing else is needed.
 */
public class EmfReflectionPolicy implements ReflectionPolicy {

    @Override
    public Collection<IntrospectMember> classAccessibleMembers(IntrospectClass<?> cls) {
        if (cls == null || cls.name() == null || !cls.name().startsWith("java.lang.ref.")) {
            return Collections.emptyList();
        }
        List<IntrospectMember> members = new ArrayList<>();
        for (IntrospectMethod m : cls.declaredMethods()) {
            if (Modifier.isPublic(m.modifiers()) && !Modifier.isNative(m.modifiers()) && !m.isConstructor()) {
                members.add(m);
            }
        }
        return members;
    }

    @Override
    public boolean isClassFoundByName(IntrospectClass<?> cls) {
        return false;
    }
}
