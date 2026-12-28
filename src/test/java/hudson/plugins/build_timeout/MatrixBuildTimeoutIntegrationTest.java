package hudson.plugins.build_timeout;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import hudson.matrix.AxisList;
import hudson.matrix.LabelAxis;
import hudson.matrix.MatrixBuild;
import hudson.matrix.MatrixProject;
import hudson.matrix.MatrixRun;
import hudson.matrix.TextAxis;
import hudson.model.Result;
import hudson.plugins.build_timeout.operations.AbortOperation;
import hudson.plugins.build_timeout.operations.FailOperation;
import hudson.plugins.build_timeout.operations.WriteDescriptionOperation;
import hudson.slaves.DumbSlave;
import hudson.slaves.OfflineCause;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.jvnet.hudson.test.Issue;
import org.jvnet.hudson.test.JenkinsRule;
import org.jvnet.hudson.test.junit.jupiter.WithJenkins;

@WithJenkins
class MatrixBuildTimeoutIntegrationTest {

    @Issue("JENKINS-62956")
    @Test
    void matrixBuildFailsOnTimeoutWhileConfigurationWaitsOnOfflineNode(JenkinsRule j) throws Exception {
        DumbSlave offlineAgent = j.createOnlineSlave();
        offlineAgent.toComputer().setTemporarilyOffline(true, new OfflineCause.ByCLI("offline for test"));

        MatrixProject project = j.jenkins.createProject(MatrixProject.class, "matrix-offline");
        project.setAxes(new AxisList(new LabelAxis("node", List.of(offlineAgent.getNodeName()))));
        project.getBuildWrappersList().add(new BuildTimeoutWrapper(
                new QuickBuildTimeOutStrategy(2_000),
                List.of(new FailOperation()),
                null));

        MatrixBuild build = project.scheduleBuild2(0).get(20, TimeUnit.SECONDS);

        j.assertBuildStatus(Result.FAILURE, build);
        j.assertLogContains("Marking the build as failed", build);
        assertTrue(build.getDuration() < 15_000, "Matrix build should be terminated by the configured timeout");
    }

    @Issue("JENKINS-62956")
    @Test
    void matrixBuildAbortsAndWritesDescriptionWhenConfigurationCannotBeScheduled(JenkinsRule j) throws Exception {
        MatrixProject project = j.jenkins.createProject(MatrixProject.class, "matrix-missing-label");
        project.setAxes(new AxisList(new LabelAxis("node", List.of("missing-node"))));
        project.getBuildWrappersList().add(new BuildTimeoutWrapper(
                new QuickBuildTimeOutStrategy(2_000),
                List.of(new WriteDescriptionOperation("Timed out after {0}m"), new AbortOperation()),
                null));

        MatrixBuild build = project.scheduleBuild2(0).get(20, TimeUnit.SECONDS);

        j.assertBuildStatus(Result.ABORTED, build);
        j.assertLogContains("Marking the build as aborted", build);
        assertEquals("Timed out after 0m", build.getDescription());
    }

    @Test
    void matrixBuildSucceedsWithinConfiguredTimeout(JenkinsRule j) throws Exception {
        MatrixProject project = j.jenkins.createProject(MatrixProject.class, "matrix-success");
        project.setAxes(new AxisList(new TextAxis("axis", "a", "b")));
        project.getBuildWrappersList().add(new BuildTimeoutWrapper(
                new QuickBuildTimeOutStrategy(30_000),
                List.of(new AbortOperation()),
                null));

        MatrixBuild build = j.buildAndAssertSuccess(project);

        assertEquals(2, build.getExactRuns().size());
        for (MatrixRun run : build.getExactRuns()) {
            assertEquals(Result.SUCCESS, run.getResult());
        }
    }
}
