package hudson.plugins.build_timeout.global;

import hudson.ExtensionList;
import hudson.matrix.AxisList;
import hudson.matrix.MatrixBuild;
import hudson.matrix.MatrixConfiguration;
import hudson.matrix.MatrixProject;
import hudson.matrix.MatrixRun;
import hudson.matrix.TextAxis;
import hudson.model.AbstractBuild;
import hudson.model.AbstractProject;
import hudson.model.BuildListener;
import hudson.model.Result;
import hudson.plugins.build_timeout.BuildStepWithTimeout;
import hudson.plugins.build_timeout.BuildTimeoutWrapper;
import hudson.plugins.build_timeout.QuickBuildTimeOutStrategy;
import hudson.plugins.build_timeout.operations.AbortOperation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.jvnet.hudson.test.JenkinsRule;
import org.jvnet.hudson.test.SleepBuilder;
import org.jvnet.hudson.test.junit.jupiter.WithJenkins;

import java.time.Duration;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@WithJenkins
class GlobalTimeOutConfigurationTest {

    private long previousMinTimeout;

    @BeforeEach
    void saveMinTimeout() {
        previousMinTimeout = BuildTimeoutWrapper.MINIMUM_TIMEOUT_MILLISECONDS;
        BuildTimeoutWrapper.MINIMUM_TIMEOUT_MILLISECONDS = 100;
    }

    @AfterEach
    void restoreMinTimeout() {
        BuildTimeoutWrapper.MINIMUM_TIMEOUT_MILLISECONDS = previousMinTimeout;
    }

    @Test
    void timeOutForHandlesMatrixAndNonProjectBuilds(JenkinsRule j) {
        GlobalTimeOutConfiguration config = ExtensionList.lookupSingleton(GlobalTimeOutConfiguration.class);
        config.setStrategy(new QuickBuildTimeOutStrategy(5_000));
        config.setOperations(List.of(new AbortOperation()));
        config.setOverwriteable(true);

        try {
            BuildStepWithTimeout stepWithTimeout = new BuildStepWithTimeout(
                    new SleepBuilder(10),
                    new QuickBuildTimeOutStrategy(10_000),
                    List.of(new AbortOperation()));

            MatrixProject matrixProject = mock(MatrixProject.class);
            when(matrixProject.getBuilders()).thenReturn(List.of(stepWithTimeout));
            MatrixBuild matrixBuild = mock(MatrixBuild.class);
            when(matrixBuild.getProject()).thenReturn(matrixProject);

            MatrixConfiguration matrixConfig = mock(MatrixConfiguration.class);
            when(matrixConfig.getParent()).thenReturn(matrixProject);
            MatrixRun matrixRun = mock(MatrixRun.class);
            when(matrixRun.getProject()).thenReturn(matrixConfig);

            @SuppressWarnings("unchecked")
            AbstractProject<?, ?> customProject = mock(AbstractProject.class);
            @SuppressWarnings("unchecked")
            AbstractBuild<?, ?> customBuild = mock(AbstractBuild.class);
            doReturn(customProject).when(customBuild).getProject();

            BuildListener listener = mock(BuildListener.class);

            assertEquals(Optional.empty(), config.timeOutFor(matrixBuild, listener));
            assertEquals(Optional.empty(), config.timeOutFor(matrixRun, listener));
            assertEquals(Optional.of(Duration.ofMillis(5_000)), config.timeOutFor(customBuild, listener));

            config.setOverwriteable(false);
            assertEquals(Optional.of(Duration.ofMillis(5_000)), config.timeOutFor(matrixBuild, listener));
            assertEquals(Optional.of(Duration.ofMillis(5_000)), config.timeOutFor(matrixRun, listener));

            when(matrixProject.getBuilders()).thenReturn(Collections.emptyList());
            config.setOverwriteable(true);
            assertEquals(Optional.of(Duration.ofMillis(5_000)), config.timeOutFor(matrixBuild, listener));
            assertEquals(Optional.of(Duration.ofMillis(5_000)), config.timeOutFor(matrixRun, listener));
        } finally {
            config.setStrategy(null);
            config.setOperations(null);
            config.setOverwriteable(false);
        }
    }

    @Test
    void matrixBuildUsesGlobalTimeoutAndRespectsOverwriteable(JenkinsRule j) throws Exception {
        GlobalTimeOutConfiguration config = ExtensionList.lookupSingleton(GlobalTimeOutConfiguration.class);
        config.setStrategy(new QuickBuildTimeOutStrategy(300));
        config.setOperations(List.of(new AbortOperation()));
        config.setOverwriteable(true);

        try {
            MatrixProject timedOutProject = j.jenkins.createProject(MatrixProject.class, "matrix-global-timeout");
            timedOutProject.setAxes(new AxisList(new TextAxis("axis", "a", "b")));
            timedOutProject.getBuildersList().add(new SleepBuilder(5_000));

            MatrixBuild abortedBuild = timedOutProject.scheduleBuild2(0).get();
            j.assertBuildStatus(Result.ABORTED, abortedBuild);

            MatrixProject overwrittenProject = j.jenkins.createProject(MatrixProject.class, "matrix-overwrite");
            overwrittenProject.setAxes(new AxisList(new TextAxis("axis", "a", "b")));
            overwrittenProject.getBuildersList().add(new BuildStepWithTimeout(
                    new SleepBuilder(600),
                    new QuickBuildTimeOutStrategy(10_000),
                    List.of(new AbortOperation())));

            MatrixBuild succeededBuild = j.buildAndAssertSuccess(overwrittenProject);
            assertEquals(2, succeededBuild.getExactRuns().size());
        } finally {
            config.setStrategy(null);
            config.setOperations(null);
            config.setOverwriteable(false);
        }
    }
}
