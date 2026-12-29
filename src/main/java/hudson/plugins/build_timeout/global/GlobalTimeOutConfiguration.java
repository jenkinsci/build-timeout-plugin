package hudson.plugins.build_timeout.global;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import hudson.Extension;
import hudson.matrix.MatrixConfiguration;
import hudson.matrix.MatrixProject;
import hudson.model.AbstractBuild;
import hudson.model.AbstractProject;
import hudson.model.BuildListener;
import hudson.model.Project;
import hudson.plugins.build_timeout.BuildTimeOutOperation;
import hudson.plugins.build_timeout.BuildTimeOutOperationDescriptor;
import hudson.plugins.build_timeout.BuildTimeOutStrategy;
import hudson.plugins.build_timeout.BuildTimeOutStrategyDescriptor;
import hudson.plugins.build_timeout.BuildStepWithTimeout;
import hudson.plugins.build_timeout.operations.AbortOperation;
import hudson.tasks.Builder;
import jenkins.model.GlobalConfiguration;
import jenkins.model.Jenkins;
import net.sf.json.JSONObject;
import org.jenkinsci.plugins.tokenmacro.MacroEvaluationException;
import org.kohsuke.stapler.StaplerRequest2;

import jakarta.inject.Inject;
import java.io.IOException;
import java.time.Duration;
import java.util.Collections;
import java.util.LinkedList;
import java.util.List;
import java.util.Optional;
import java.util.logging.Logger;
import java.util.stream.Collectors;

import static java.util.logging.Level.WARNING;

@Extension
public class GlobalTimeOutConfiguration extends GlobalConfiguration implements TimeOutProvider {
    private static final Logger log = Logger.getLogger(GlobalTimeOutConfiguration.class.getName());
    private transient Jenkins jenkins;
    private BuildTimeOutStrategy strategy;
    private List<BuildTimeOutOperation> operations;
    private boolean overwriteable;

    public GlobalTimeOutConfiguration() {
        load();
    }

    @Inject
    public void setJenkins(Jenkins jenkins) {
        this.jenkins = jenkins;
    }

    /**
     * Unchecking the 'Enable Global Timeout' box sends a null object for
     * timeout.global in the json representation of the form submission.
     *
     * Binding this to the current class leaves the previous values.
     * To get around this binding problem, we explicitly null out these fields
     * before saving.
     *
     * @param req the request object
     * @param json form data as json
     * @return always true
     */
    @Override
    public boolean configure(StaplerRequest2 req, JSONObject json) {
        JSONObject settings = json.getJSONObject("timeout").getJSONObject("global");
        overwriteable = false;
        if (settings.isNullObject()) {
            strategy = null;
            operations = null;
            log.info("global timeout has been cleared");
        } else {
            req.bindJSON(this, settings);
            log.info(() -> String.format("global timeout updated to %s with operations: %s", strategy, describeOperations()));
        }
        save();
        return true;
    }

    @Override
    public synchronized void load() {
        super.load();
        log.info(() -> {
            if (strategy == null) {
                return "global timeout not set";
            }
            return String.format("global timeout loaded as %s with operations: %s", strategy, describeOperations());
        });
    }

    @Override
    public Optional<Duration> timeOutFor(AbstractBuild<?,?> build, BuildListener listener) {
        try {
            Optional<Builder> timeoutBuildStep = getBuilders(build).stream()
                    .filter(builder -> builder instanceof BuildStepWithTimeout)
                    .findAny();

            if (strategy == null || (timeoutBuildStep.isPresent() && getOverwriteable())) {
                return Optional.empty();
            }
            return Optional.of(Duration.ofMillis(strategy.getTimeOut(build, listener)));
        } catch (InterruptedException | MacroEvaluationException | IOException e) {
            log.log(WARNING, e, () -> String.format("%s failed to determine time out", build.getExternalizableId()));
            return Optional.empty();
        }
    }

    private static List<Builder> getBuilders(AbstractBuild<?, ?> build) {
        AbstractProject<?, ?> project = build.getProject();
        try {
            Optional<List<Builder>> matrixBuilders = MatrixSupport.getBuilders(project);
            if (matrixBuilders.isPresent()) {
                return matrixBuilders.get();
            }
        } catch (LinkageError ignored) {
            // matrix-project plugin is an optional dependency
        }
        if (project instanceof Project<?, ?> p) {
            return p.getBuilders();
        }
        return Collections.emptyList();
    }

    private static final class MatrixSupport {
        @SuppressFBWarnings(
                value = "RCN_REDUNDANT_NULLCHECK_OF_NONNULL_VALUE",
                justification = "MatrixConfiguration#getParent may be null in mocked or partially initialized builds")
        private static Optional<List<Builder>> getBuilders(AbstractProject<?, ?> project) {
            if (project instanceof MatrixProject matrixProject) {
                return Optional.of(matrixProject.getBuilders());
            }
            if (project instanceof MatrixConfiguration matrixConfiguration) {
                MatrixProject parent = matrixConfiguration.getParent();
                return Optional.of(parent != null ? parent.getBuilders() : Collections.emptyList());
            }
            return Optional.empty();
        }
    }

    public boolean isEnabled() {
        return strategy != null;
    }

    public boolean getOverwriteable() {
        return overwriteable;
    }

    public void setOverwriteable(boolean overwriteable) {
        this.overwriteable = overwriteable;
    }

    @Override
    public List<BuildTimeOutOperation> getOperations() {
        List<BuildTimeOutOperation> nullSafe = operations == null ? new LinkedList<>() : operations;
        if (nullSafe.isEmpty()) {
            nullSafe.add(new AbortOperation());
        }
        return nullSafe;
    }

    public void setOperations(List<BuildTimeOutOperation> operations) {
        this.operations = operations;
    }

    public BuildTimeOutStrategy getStrategy() {
        return strategy;
    }

    public void setStrategy(BuildTimeOutStrategy strategy) {
        this.strategy = strategy;
    }

    public List<BuildTimeOutStrategyDescriptor> getAllStrategies() {
        return jenkins.getDescriptorList(BuildTimeOutStrategy.class);
    }

    public List<BuildTimeOutOperationDescriptor> getAllOperations() {
        return jenkins.getDescriptorList(BuildTimeOutOperation.class);
    }

    private String describeOperations() {
        List<BuildTimeOutOperation> nullSafe = operations == null ? Collections.emptyList() : operations;
        if (nullSafe.isEmpty()) {
            return "(none)";
        }
        return nullSafe.stream()
                .map(BuildTimeOutOperation::getClass)
                .map(Class::getSimpleName)
                .sorted()
                .collect(Collectors.joining(", "));
    }
}
