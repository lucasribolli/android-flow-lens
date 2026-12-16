package dev.flowlens.gradle;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.GsonBuilder;
import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.gradle.api.DefaultTask;
import org.gradle.api.GradleException;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.provider.ListProperty;
import org.gradle.api.tasks.Input;
import org.gradle.api.tasks.InputFile;
import org.gradle.api.tasks.OutputFile;
import org.gradle.api.tasks.PathSensitive;
import org.gradle.api.tasks.PathSensitivity;
import org.gradle.api.tasks.TaskAction;
import org.gradle.work.DisableCachingByDefault;

/** Applies an explicit, project-owned CI policy to a complete Flow Lens finding index. */
@DisableCachingByDefault(because = "The gate decision is a small CI report")
public abstract class CheckFlowTask extends DefaultTask {
    @InputFile
    @PathSensitive(PathSensitivity.NONE)
    public abstract RegularFileProperty getFindingsFile();

    @Input
    public abstract ListProperty<String> getFailOnRules();

    @OutputFile
    public abstract RegularFileProperty getDecisionFile();

    @TaskAction
    public void check() {
        Path path = getFindingsFile().get().getAsFile().toPath();
        Set<String> blockedRules = new TreeSet<>();
        for (String rule : getFailOnRules().get()) {
            if (rule == null || rule.isBlank()) {
                throw new GradleException("flowLens.failOnRules cannot contain blank rule IDs");
            }
            blockedRules.add(rule);
        }

        JsonObject report;
        try (Reader reader = Files.newBufferedReader(path)) {
            JsonElement parsed = JsonParser.parseReader(reader);
            if (!parsed.isJsonObject()) throw new GradleException("Invalid Flow Lens finding index: " + path);
            report = parsed.getAsJsonObject();
        } catch (IOException | JsonParseException error) {
            throw new GradleException("Cannot read Flow Lens finding index: " + path, error);
        }
        JsonObject analysis = requireObject(report, "analysis", path);
        String status = requireString(analysis, "status", path);
        if (!"complete-within-declared-scope".equals(status)) {
            throw new GradleException("Flow Lens analysis is not complete within its declared scope (" + status
                    + "): " + path);
        }
        JsonArray availableRules = requireArray(analysis, "availableRuleIds", path);
        Set<String> availableRuleIds = new TreeSet<>();
        for (JsonElement element : availableRules) {
            if (!element.isJsonPrimitive() || !element.getAsJsonPrimitive().isString()) {
                throw new GradleException("Invalid available rule ID in " + path);
            }
            availableRuleIds.add(element.getAsString());
        }
        for (String rule : blockedRules) {
            if (!availableRuleIds.contains(rule)) {
                throw new GradleException("flowLens.failOnRules contains unknown rule ID '" + rule
                        + "'; available IDs: " + availableRuleIds);
            }
        }
        JsonArray findings = requireArray(report, "findings", path);
        List<String> matches = new ArrayList<>();
        JsonArray blockedFindings = new JsonArray();
        for (JsonElement element : findings) {
            if (!element.isJsonObject()) throw new GradleException("Invalid finding in " + path);
            JsonObject finding = element.getAsJsonObject();
            String rule = requireString(finding, "rule", path);
            String id = requireString(finding, "id", path);
            if (blockedRules.contains(rule)) {
                matches.add(id + " (" + rule + ")");
                JsonObject blockedFinding = new JsonObject();
                blockedFinding.addProperty("id", id);
                blockedFinding.addProperty("rule", rule);
                blockedFindings.add(blockedFinding);
            }
        }
        JsonObject decision = new JsonObject();
        decision.addProperty("status", matches.isEmpty() ? "pass" : "blocked");
        decision.addProperty("findingCount", findings.size());
        decision.addProperty("blockedCount", matches.size());
        JsonArray configuredRules = new JsonArray();
        blockedRules.forEach(configuredRules::add);
        decision.add("failOnRules", configuredRules);
        decision.add("blockedFindings", blockedFindings);
        Path decisionPath = getDecisionFile().get().getAsFile().toPath();
        try {
            Files.createDirectories(decisionPath.getParent());
            Files.writeString(decisionPath, new GsonBuilder().setPrettyPrinting().create().toJson(decision));
        } catch (IOException error) {
            throw new GradleException("Cannot write Flow Lens gate decision: " + decisionPath, error);
        }
        getLogger().lifecycle("Flow Lens gate: {} findings, {} blocked by policy, {} configured rule(s)",
                findings.size(), matches.size(), blockedRules.size());
        if (blockedRules.isEmpty()) {
            getLogger().warn("Flow Lens gate is report-only: configure flowLens.failOnRules to block findings");
        }
        if (!matches.isEmpty()) {
            String examples = String.join(", ", matches.subList(0, Math.min(5, matches.size())));
            throw new GradleException("Flow Lens blocked " + matches.size() + " finding(s): " + examples
                    + ". Inspect " + path);
        }
    }

    private static JsonObject requireObject(JsonObject value, String field, Path path) {
        JsonElement element = value.get(field);
        if (element == null || !element.isJsonObject())
            throw new GradleException("Flow Lens finding index is missing object '" + field + "': " + path);
        return element.getAsJsonObject();
    }

    private static JsonArray requireArray(JsonObject value, String field, Path path) {
        JsonElement element = value.get(field);
        if (element == null || !element.isJsonArray())
            throw new GradleException("Flow Lens finding index is missing array '" + field + "': " + path);
        return element.getAsJsonArray();
    }

    private static String requireString(JsonObject value, String field, Path path) {
        JsonElement element = value.get(field);
        if (element == null || !element.isJsonPrimitive() || !element.getAsJsonPrimitive().isString())
            throw new GradleException("Flow Lens finding index is missing string '" + field + "': " + path);
        return element.getAsString();
    }
}
