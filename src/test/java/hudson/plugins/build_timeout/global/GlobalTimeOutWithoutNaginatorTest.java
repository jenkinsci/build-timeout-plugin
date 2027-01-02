package hudson.plugins.build_timeout.global;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import hudson.ExtensionList;
import hudson.matrix.AxisList;
import hudson.matrix.MatrixBuild;
import hudson.matrix.MatrixProject;
import hudson.matrix.MatrixRun;
import hudson.matrix.TextAxis;
import hudson.model.BuildListener;
import hudson.model.StreamBuildListener;
import hudson.plugins.build_timeout.BuildStepWithTimeout;
import hudson.plugins.build_timeout.QuickBuildTimeOutStrategy;
import hudson.plugins.build_timeout.operations.AbortOperation;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.jvnet.hudson.test.SleepBuilder;
import org.jvnet.hudson.test.junit.jupiter.RealJenkinsExtension;

class GlobalTimeOutWithoutNaginatorTest {

    @RegisterExtension
    private final RealJenkinsExtension rr = new RealJenkinsExtension().omitPlugins("naginator");

    @Test
    void overwriteableMatrixBuildIgnoresGlobalTimeoutWhenNaginatorAbsent() throws Throwable {
        rr.then(r -> {
            assertNull(r.jenkins.getPlugin("naginator"));
            assertNotNull(r.jenkins.getPlugin("matrix-project"));

            GlobalTimeOutConfiguration config = ExtensionList.lookupSingleton(GlobalTimeOutConfiguration.class);
            config.setStrategy(new QuickBuildTimeOutStrategy(500));
            config.setOperations(List.of(new AbortOperation()));
            config.setOverwriteable(true);

            try {
                MatrixProject project = r.jenkins.createProject(MatrixProject.class, "matrix-overwrite");
                project.setAxes(new AxisList(new TextAxis("axis", "a")));
                project.getBuildersList().add(new BuildStepWithTimeout(
                        new SleepBuilder(2_000),
                        new QuickBuildTimeOutStrategy(30_000),
                        List.of(new AbortOperation())));

                MatrixBuild build = r.buildAndAssertSuccess(project);
                MatrixRun run = build.getExactRuns().get(0);
                BuildListener listener = new StreamBuildListener(System.out, StandardCharsets.UTF_8);
                assertEquals(Optional.empty(), config.timeOutFor(build, listener));
                assertEquals(Optional.empty(), config.timeOutFor(run, listener));
            } finally {
                config.setStrategy(null);
                config.setOperations(null);
                config.setOverwriteable(false);
            }
        });
    }
}
