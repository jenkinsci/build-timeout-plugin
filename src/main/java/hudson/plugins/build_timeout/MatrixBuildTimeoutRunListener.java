package hudson.plugins.build_timeout;

import hudson.Extension;
import hudson.Launcher;
import hudson.matrix.MatrixBuild;
import hudson.model.AbstractBuild;
import hudson.model.BuildListener;
import hudson.model.Environment;
import hudson.model.Run.RunnerAbortedException;
import hudson.model.listeners.RunListener;
import java.io.IOException;

/**
 * Applies a job's configured {@link BuildTimeoutWrapper} to parent {@link MatrixBuild}
 * executions because {@link MatrixBuild} does not invoke {@code BuildWrapper#setUp} itself.
 */
@Extension(optional = true)
public class MatrixBuildTimeoutRunListener extends RunListener<MatrixBuild> {

    @Override
    public Environment setUpEnvironment(
            @SuppressWarnings("rawtypes") AbstractBuild build, Launcher launcher, BuildListener listener)
            throws IOException, InterruptedException, RunnerAbortedException {
        if (build instanceof MatrixBuild matrixBuild) {
            BuildTimeoutWrapper wrapper =
                    matrixBuild.getParent().getBuildWrappersList().get(BuildTimeoutWrapper.class);
            if (wrapper != null) {
                return wrapper.setUp(matrixBuild, launcher, listener);
            }
        }
        return super.setUpEnvironment(build, launcher, listener);
    }
}
