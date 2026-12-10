package org.eclipse.core.resources;

/**
 * Placeholder for Eclipse's workspace file type, which appears in the signature of Emfatic's
 * Writer.write(Resource, IProgressMonitor, IFile). The editor always passes null, and the
 * Eclipse workspace is not on the class path.
 */
public interface IFile {
}
