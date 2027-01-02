package hudson.plugins.build_timeout.global;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import hudson.matrix.AxisList;
import hudson.matrix.LabelAxis;
import hudson.matrix.MatrixBuild;
import hudson.matrix.MatrixProject;
import hudson.matrix.MatrixRun;
import hudson.matrix.TextAxis;
import hudson.model.Result;
import hudson.plugins.build_timeout.QuickBuildTimeOutStrategy;
import java.util.List;
import java.util.concurrent.TimeUnit;
import jenkins.model.GlobalConfiguration;
import org.junit.jupiter.api.Test;
import org.jvnet.hudson.test.Issue;
import org.jvnet.hudson.test.JenkinsRule;
import org.jvnet.hudson.test.junit.jupiter.WithJenkins;

/**
 * Runs real Matrix builds through the global timeout, so a cast that only works for
 * {@link hudson.model.Project} fails here instead of in a release.
 */
@WithJenkins
class GlobalTimeOutMatrixBuildTest {

    @Issue("108")
    @Test
    void matrixBuildSucceedsWhenGlobalTimeoutIsDisabled(JenkinsRule j) throws Exception {
        MatrixProject project = createMatrixProject(j);

        MatrixBuild build = j.buildAndAssertSuccess(project);

        assertEquals(2, build.getExactRuns().size());
        for (MatrixRun run : build.getExactRuns()) {
            assertEquals(Result.SUCCESS, run.getResult());
        }
    }

    @Issue("108")
    @Test
    void matrixBuildSucceedsWithinTheGlobalTimeout(JenkinsRule j) throws Exception {
        setGlobalTimeout(300_000);
        MatrixProject project = createMatrixProject(j);

        MatrixBuild build = j.buildAndAssertSuccess(project);

        assertEquals(2, build.getExactRuns().size());
    }

    @Issue("108")
    @Test
    void matrixBuildIsAbortedByTheGlobalTimeout(JenkinsRule j) throws Exception {
        setGlobalTimeout(3_000);
        MatrixProject project = createMatrixProject(j);
        // no node has this label, so the configurations stay queued and only the parent's own timer can stop it
        project.setAxes(new AxisList(new LabelAxis("label", List.of("no-such-node"))));

        // without the parent's timer the build would wait for the queued configurations forever
        MatrixBuild build = project.scheduleBuild2(0).get(60, TimeUnit.SECONDS);

        j.assertBuildStatus(Result.ABORTED, build);
        // printed by the abort operation before it interrupts the build, so it cannot race with the end of the log
        j.assertLogContains("Marking the build as aborted", build);
        assertTrue(build.getDuration() < 30_000, "the global timeout should stop the build long before the test ends");
    }

    private static MatrixProject createMatrixProject(JenkinsRule j) throws Exception {
        MatrixProject project = j.jenkins.createProject(MatrixProject.class, "matrix");
        project.setAxes(new AxisList(new TextAxis("platform", "linux", "windows")));
        return project;
    }

    private static void setGlobalTimeout(long millis) {
        GlobalConfiguration.all().get(GlobalTimeOutConfiguration.class).setStrategy(new QuickBuildTimeOutStrategy(millis));
    }
}
