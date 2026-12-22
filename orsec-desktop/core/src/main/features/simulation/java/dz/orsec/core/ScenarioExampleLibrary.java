package dz.orsec.core;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.stream.Stream;

/** Loads only strictly validated, exercise-only scenario JSON files as optional generation examples. */
public final class ScenarioExampleLibrary {
    public static final int MAX_EXAMPLES = 24;
    public static final long MAX_TOTAL_BYTES = 512L * 1024;

    private ScenarioExampleLibrary() { }

    public record Preparation(Path directory, List<String> examples, int discoveredFiles,
                              int rejectedFiles, int omittedFiles, List<String> diagnostics) {
        public Preparation {
            directory = Objects.requireNonNull(directory).toAbsolutePath().normalize();
            examples = List.copyOf(examples);
            diagnostics = List.copyOf(diagnostics);
        }

        public int validFiles() { return examples.size(); }

        public boolean ready() { return !examples.isEmpty(); }

        public String statusMessage() {
            StringBuilder message = new StringBuilder()
                .append(validFiles()).append(validFiles() == 1 ? " scénario validé" : " scénarios validés")
                .append(" dans ").append(directory);
            if (rejectedFiles > 0) message.append(" · ").append(rejectedFiles).append(" fichier(s) invalide(s) ignoré(s)");
            if (omittedFiles > 0) message.append(" · ").append(omittedFiles).append(" fichier(s) non chargé(s), limite atteinte");
            if (!diagnostics.isEmpty()) message.append(" · ").append(String.join(" ; ", diagnostics));
            if (ready()) message.append(". Ils seront joints comme contexte à la prochaine génération, sans entraînement du modèle.");
            return message.toString();
        }
    }

    /** The launch scripts set the working directory to orsec-desktop; the second path supports IDE/repository-root launches. */
    public static Path defaultDirectory() {
        String configured = System.getProperty("orsec.scenario.examples.dir", "").strip();
        if (!configured.isEmpty()) return Path.of(configured).toAbsolutePath().normalize();
        Path projectDirectory = Path.of("scenario-examples");
        if (Files.isDirectory(projectDirectory)) return projectDirectory.toAbsolutePath().normalize();
        Path repositoryDirectory = Path.of("orsec-desktop", "scenario-examples");
        if (Files.isDirectory(repositoryDirectory)) return repositoryDirectory.toAbsolutePath().normalize();
        return projectDirectory.toAbsolutePath().normalize();
    }

    public static Preparation prepareDefault() throws IOException {
        return prepare(defaultDirectory());
    }

    /**
     * Reads the top-level .json files in alphabetical order. Invalid files are reported and skipped;
     * every included file must pass the same SimulationScenario parser used for scenario import.
     */
    public static Preparation prepare(Path directory) throws IOException {
        Path root = Objects.requireNonNull(directory, "directory").toAbsolutePath().normalize();
        if (!Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("Dossier d’exemples introuvable : " + root);
        }

        List<Path> files;
        try (Stream<Path> entries = Files.list(root)) {
            files = entries
                .filter(path -> Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS))
                .filter(path -> path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".json"))
                .sorted(Comparator.comparing(path -> path.getFileName().toString().toLowerCase(Locale.ROOT)))
                .toList();
        }

        List<String> examples = new ArrayList<>();
        List<String> diagnostics = new ArrayList<>();
        int rejected = 0;
        int omitted = 0;
        long totalBytes = 0;
        for (int index = 0; index < files.size(); index++) {
            Path file = files.get(index);
            if (examples.size() >= MAX_EXAMPLES) {
                omitted += files.size() - index;
                break;
            }
            try {
                long size = Files.size(file);
                if (size <= 0 || size > SimulationScenario.MAX_JSON_BYTES) {
                    throw new IOException("taille hors limite (48 Kio maximum)");
                }
                if (totalBytes + size > MAX_TOTAL_BYTES) {
                    omitted += files.size() - index;
                    break;
                }
                SimulationScenario scenario = SimulationScenario.read(file);
                String normalized = scenario.toJson();
                long normalizedBytes = normalized.getBytes(java.nio.charset.StandardCharsets.UTF_8).length;
                if (totalBytes + normalizedBytes > MAX_TOTAL_BYTES) {
                    omitted += files.size() - index;
                    break;
                }
                examples.add(normalized);
                totalBytes += normalizedBytes;
            } catch (IOException | IllegalArgumentException invalid) {
                rejected++;
                if (diagnostics.size() < 5) {
                    String reason = Objects.toString(invalid.getMessage(), "JSON invalide").replace('\n', ' ').trim();
                    if (reason.length() > 150) reason = reason.substring(0, 150);
                    diagnostics.add(file.getFileName() + " : " + reason);
                }
            }
        }
        if (rejected > diagnostics.size()) diagnostics.add("et " + (rejected - diagnostics.size()) + " autre(s)");
        return new Preparation(root, examples, files.size(), rejected, omitted, diagnostics);
    }
}
