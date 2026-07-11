package com.plateforme.ai.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.plateforme.ai.dto.ExportCompositionRequest;
import com.plateforme.ai.repository.CompositionRepository;
import com.plateforme.ecosystem.storage.StorageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/**
 * Exports a composition to MP4 using the correct architecture:
 *
 *  1. [Node / @remotion/renderer]  renders all visual tracks pixel-perfectly
 *     using the same React StudioComposition component as the browser preview.
 *     → visual.mp4  (muted or with background-video audio)
 *
 *  2. [FFmpeg / amix]  mixes the composition's dedicated audio + voiceover
 *     tracks on top of the visual render.
 *     → final.mp4
 *
 *  3. [StorageService]  uploads final.mp4 to R2.
 *
 * This replaces the previous FFmpeg+Java-AWT pipeline which could never be
 * pixel-perfect (different rendering engine, no emoji, no text presets, etc.).
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class CompositionExportService {

    /** Timeout for the Remotion Node render (long video can take minutes). */
    private static final int REMOTION_TIMEOUT_MIN = 30;
    /** Timeout for individual FFmpeg audio-mix commands. */
    private static final int FFMPEG_TIMEOUT_MIN = 10;

    /**
     * Path to the Remotion render script.
     * Configurable via application property; defaults to sibling frontend dir.
     */
    @Value("${remotion.script-path:#{systemProperties['user.dir'] + '/../frontend/scripts/render-composition.mjs'}}")
    private String remotionScriptPath;

    /**
     * Node.js executable.  Override with e.g. /usr/local/bin/node if needed.
     */
    @Value("${remotion.node-bin:node}")
    private String nodeBin;

    private final CompositionRepository compositionRepository;
    private final ObjectMapper objectMapper;
    private final StorageService storageService;

    private final ConcurrentHashMap<UUID, Integer> exportProgress = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<UUID, ExportCompositionRequest> exportOptions = new ConcurrentHashMap<>();

    public int getProgress(UUID compositionId) {
        return exportProgress.getOrDefault(compositionId, 5);
    }

    // ─── Entry point ──────────────────────────────────────────────────────────

    @Async("aiExecutor")
    public void runExport(UUID compositionId, ExportCompositionRequest options) {
        exportOptions.put(compositionId, options != null ? options : new ExportCompositionRequest(
                null, null, null, null, null));
        exportProgress.put(compositionId, 5);
        Path workDir = null;
        try {
            workDir = Files.createTempDirectory("export-" + compositionId + "-");
            log.info("Export {}: début workDir={}", compositionId, workDir);

            var comp = compositionRepository.findById(compositionId)
                    .orElseThrow(() -> new IllegalStateException("Composition introuvable"));

            ExportCompositionRequest opts = exportOptions.get(compositionId);
            String exportUrl = buildExport(compositionId, comp.getCompositionJson(), workDir, opts);

            comp.setExportStatus("done");
            comp.setExportUrl(exportUrl);
            comp.setUpdatedAt(LocalDateTime.now());
            compositionRepository.save(comp);
            exportProgress.put(compositionId, 100);
            log.info("Export {} → done (url={})", compositionId, exportUrl);

        } catch (Exception e) {
            log.error("Export {} échoué: {}", compositionId, e.getMessage(), e);
            exportProgress.put(compositionId, 0);
            compositionRepository.findById(compositionId).ifPresent(c -> {
                c.setExportStatus("failed");
                c.setUpdatedAt(LocalDateTime.now());
                compositionRepository.save(c);
            });
        } finally {
            exportOptions.remove(compositionId);
            if (workDir != null) deleteRecursively(workDir);
        }
    }

    // ─── Pipeline ─────────────────────────────────────────────────────────────

    private String buildExport(UUID compositionId, String json, Path workDir,
                               ExportCompositionRequest opts) throws Exception {
        JsonNode root = objectMapper.readTree(json);
        double fps = opts.resolvedFps();

        // ── Step 1 : Remotion visual render ──────────────────────────────────
        Path jsonFile   = workDir.resolve("composition.json");
        Path optionsFile = workDir.resolve("export-options.json");
        Path visualMp4  = workDir.resolve("visual.mp4");
        Files.writeString(jsonFile, json, StandardCharsets.UTF_8);
        writeExportOptions(optionsFile, opts, root);

        exportProgress.put(compositionId, 10);
        runRemotion(compositionId, jsonFile, optionsFile, visualMp4);
        exportProgress.put(compositionId, 85);
        log.info("Export {}: rendu Remotion terminé → {}", compositionId, visualMp4.getFileName());

        // ── Step 2 : FFmpeg audio mix ─────────────────────────────────────────
        Path finalMp4 = workDir.resolve("final.mp4");
        List<JsonNode> audioClips = collectAudioClips(root.path("tracks"));

        if (!audioClips.isEmpty()) {
            mixAudio(visualMp4, audioClips, workDir, finalMp4, fps);
        } else if (probeHasAudio(visualMp4)) {
            Files.copy(visualMp4, finalMp4, StandardCopyOption.REPLACE_EXISTING);
        } else {
            addSilentAudio(visualMp4, finalMp4);
        }

        exportProgress.put(compositionId, 95);

        // ── Step 3 : Upload to R2 ─────────────────────────────────────────────
        String safeName = opts.resolvedFileName();
        String key = "exports/" + compositionId + "/" + safeName + ".mp4";
        try (InputStream in = Files.newInputStream(finalMp4)) {
            return storageService.uploadPublicFile(key, in, Files.size(finalMp4), "video/mp4");
        }
    }

    private void writeExportOptions(Path optionsFile, ExportCompositionRequest opts, JsonNode composition)
            throws IOException {
        ObjectNode node = objectMapper.createObjectNode();
        node.put("resolution", opts.resolvedResolution());
        node.put("quality", opts.resolvedQuality());
        node.put("fps", opts.resolvedFps());
        node.put("format", opts.resolvedFormat());
        node.put("fileName", opts.resolvedFileName());
        node.put("formatProject", composition.path("format").asText("9:16"));
        node.put("customAspectW", composition.path("customAspectW").asInt(0));
        node.put("customAspectH", composition.path("customAspectH").asInt(0));
        objectMapper.writerWithDefaultPrettyPrinter().writeValue(optionsFile.toFile(), node);
    }

    // ─── Remotion render ──────────────────────────────────────────────────────

    /**
     * Invokes the Node.js Remotion render script as a child process.
     * Streams stdout (progress lines) to the logger at DEBUG level.
     */
    private void runRemotion(UUID compositionId, Path compositionJson, Path optionsJson, Path outputMp4)
            throws Exception {
        Path script = Path.of(remotionScriptPath).toAbsolutePath().normalize();
        if (!Files.exists(script)) {
            throw new IllegalStateException(
                    "Script Remotion introuvable : " + script +
                    ". Vérifiez la propriété remotion.script-path.");
        }

        List<String> cmd = List.of(
                nodeBin,
                script.toString(),
                compositionJson.toAbsolutePath().toString(),
                outputMp4.toAbsolutePath().toString(),
                optionsJson.toAbsolutePath().toString()
        );

        log.info("Remotion render: {}", String.join(" ", cmd));

        Process process = new ProcessBuilder(cmd)
                .redirectErrorStream(true)
                .start();

        StringBuilder fullOutput = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                fullOutput.append(line).append('\n');
                if (line.contains("progress=")) {
                    int pct = parseRemotionProgress(line);
                    if (pct >= 0) {
                        int mapped = 10 + (int) Math.round(pct * 0.75);
                        exportProgress.put(compositionId, Math.min(84, mapped));
                    }
                    log.info("  remotion | {}", line);
                } else if (line.contains("[remotion-render]")) {
                    log.info("  remotion | {}", line);
                } else {
                    log.debug("  remotion | {}", line);
                }
            }
        }

        boolean done = process.waitFor(REMOTION_TIMEOUT_MIN, TimeUnit.MINUTES);
        if (!done) {
            process.destroyForcibly();
            throw new IllegalStateException("Remotion render timeout après " + REMOTION_TIMEOUT_MIN + " min");
        }
        if (process.exitValue() != 0) {
            log.error("Remotion render FAILED (exit={}):\n{}", process.exitValue(), truncate(fullOutput.toString(), 3000));
            throw new IllegalStateException("Remotion render exit=" + process.exitValue());
        }
        if (!Files.exists(outputMp4) || Files.size(outputMp4) == 0) {
            throw new IllegalStateException("Remotion n'a pas produit de fichier de sortie : " + outputMp4);
        }
    }

    // ─── Audio mixing (FFmpeg) ────────────────────────────────────────────────

    private List<JsonNode> collectAudioClips(JsonNode tracks) {
        List<JsonNode> clips = new ArrayList<>();
        for (String trackName : List.of("audio", "voiceover")) {
            JsonNode arr = tracks.path(trackName);
            if (arr.isArray()) arr.forEach(clips::add);
        }
        clips.removeIf(c -> {
            String url = c.path("url").asText(null);
            return url == null || url.isBlank();
        });
        return clips;
    }

    private void mixAudio(Path videoFile, List<JsonNode> audioClips,
                           Path workDir, Path output, double fps) throws Exception {
        List<String> cmd = new ArrayList<>();
        cmd.add("ffmpeg");
        cmd.add("-y");
        cmd.addAll(List.of("-i", videoFile.toString()));

        List<Path> audioFiles = new ArrayList<>();
        for (int i = 0; i < audioClips.size(); i++) {
            String url = audioClips.get(i).path("url").asText();
            try {
                Path af = downloadAsset(url, workDir, "audio_" + i);
                audioFiles.add(af);
                cmd.addAll(List.of("-i", af.toString()));
            } catch (Exception e) {
                log.warn("Audio clip {} ignoré : {}", i, e.getMessage());
                audioFiles.add(null);
            }
        }

        StringBuilder filterComplex = new StringBuilder();
        List<String> audioLabels   = new ArrayList<>();
        int inputIdx = 1;

        for (int i = 0; i < audioClips.size(); i++) {
            if (audioFiles.get(i) == null) { inputIdx++; continue; }

            JsonNode clip    = audioClips.get(i);
            double startMs   = clip.path("startTime").asDouble(0) * 1000;
            double durationS = clip.path("endTime").asDouble(0) - clip.path("startTime").asDouble(0);
            double volume    = clip.path("volume").asDouble(1.0);
            boolean muted    = clip.path("muted").asBoolean(false);
            double fadeIn    = clip.path("fadeIn").asDouble(0);
            double fadeOut   = clip.path("fadeOut").asDouble(0);

            if (muted || volume <= 0) { inputIdx++; continue; }

            String label = "[a" + i + "]";
            String chain = "[" + inputIdx + ":a]";
            if (durationS > 0) chain += "atrim=0:" + fmt(durationS) + ",asetpts=PTS-STARTPTS,";
            if (Math.abs(volume - 1.0) > 0.01) chain += "volume=" + fmt(volume) + ",";
            if (fadeIn  > 0) chain += "afade=t=in:st=0:d="  + fmt(fadeIn)  + ",";
            if (fadeOut > 0 && durationS > fadeOut)
                chain += "afade=t=out:st=" + fmt(durationS - fadeOut) + ":d=" + fmt(fadeOut) + ",";
            long delayMs = Math.max(0, (long) startMs);
            chain += "adelay=" + delayMs + "|" + delayMs;
            filterComplex.append(chain).append(label).append(";");
            audioLabels.add(label);
            inputIdx++;
        }

        if (audioLabels.isEmpty()) {
            addSilentAudio(videoFile, output);
            return;
        }

        boolean videoHasAudio = probeHasAudio(videoFile);
        if (videoHasAudio) audioLabels.add(0, "[0:a]");

        if (audioLabels.size() == 1) {
            filterComplex.append(audioLabels.get(0)).append("anull[aout]");
        } else {
            audioLabels.forEach(filterComplex::append);
            filterComplex.append("amix=inputs=").append(audioLabels.size())
                         .append(":duration=first:normalize=0[aout]");
        }

        cmd.addAll(List.of("-filter_complex", filterComplex.toString()));
        cmd.addAll(List.of("-map", "0:v", "-map", "[aout]"));
        cmd.addAll(List.of("-c:v", "copy", "-c:a", "aac", "-b:a", "128k", "-shortest"));
        cmd.add(output.toString());

        runFfmpeg("audio-mix", cmd.toArray(new String[0]));
    }

    private void addSilentAudio(Path input, Path output) throws Exception {
        runFfmpeg("silent-audio",
                "-y", "-i", input.toString(),
                "-f", "lavfi", "-i", "anullsrc=r=44100:cl=stereo",
                "-c:v", "copy", "-c:a", "aac", "-b:a", "128k",
                "-shortest", output.toString());
    }

    private boolean probeHasAudio(Path video) {
        try {
            Process p = new ProcessBuilder(
                    "ffprobe", "-v", "quiet", "-select_streams", "a",
                    "-show_entries", "stream=codec_type",
                    "-of", "csv=p=0", video.toString())
                    .redirectErrorStream(true).start();
            String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
            p.waitFor(10, TimeUnit.SECONDS);
            return out.contains("audio");
        } catch (Exception e) {
            return false;
        }
    }

    // ─── Utilities ────────────────────────────────────────────────────────────

    private Path downloadAsset(String url, Path workDir, String name) throws Exception {
        String ext = "bin";
        String path = java.net.URI.create(url).getPath();
        int dot = path.lastIndexOf('.');
        if (dot >= 0) ext = path.substring(dot + 1).toLowerCase().replaceAll("[^a-z0-9]", "");
        if (ext.isEmpty()) ext = "bin";

        Path dest = workDir.resolve(name + "." + ext);
        java.net.http.HttpClient http = java.net.http.HttpClient.newBuilder()
                .connectTimeout(java.time.Duration.ofSeconds(30))
                .followRedirects(java.net.http.HttpClient.Redirect.NORMAL)
                .build();
        java.net.http.HttpRequest req = java.net.http.HttpRequest.newBuilder()
                .uri(java.net.URI.create(url))
                .timeout(java.time.Duration.ofSeconds(120))
                .GET().build();
        var response = http.send(req, java.net.http.HttpResponse.BodyHandlers.ofFile(dest));
        if (response.statusCode() >= 300) {
            throw new IOException("HTTP " + response.statusCode() + " pour " + url);
        }
        return dest;
    }

    private void runFfmpeg(String label, String... cmd) throws Exception {
        List<String> full = new ArrayList<>(Arrays.asList(cmd));
        if (!full.get(0).equals("ffmpeg")) full.add(0, "ffmpeg");
        log.debug("ffmpeg [{}]: {}", label, String.join(" ", full));
        Process p = new ProcessBuilder(full).redirectErrorStream(true).start();
        String output = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        boolean done  = p.waitFor(FFMPEG_TIMEOUT_MIN, TimeUnit.MINUTES);
        if (!done) {
            p.destroyForcibly();
            throw new IllegalStateException("FFmpeg [" + label + "] timeout");
        }
        if (p.exitValue() != 0) {
            log.error("FFmpeg [{}] exit={}\n{}", label, p.exitValue(), truncate(output, 2000));
            throw new IllegalStateException("FFmpeg [" + label + "] exit=" + p.exitValue());
        }
    }

    private static int parseRemotionProgress(String line) {
        int idx = line.indexOf("progress=");
        if (idx < 0) return -1;
        try {
            String tail = line.substring(idx + 9).trim();
            int end = 0;
            while (end < tail.length() && Character.isDigit(tail.charAt(end))) end++;
            return Integer.parseInt(tail.substring(0, end));
        } catch (Exception e) {
            return -1;
        }
    }

    private static String fmt(double v) {
        return String.format(java.util.Locale.US, "%.4f", v);
    }

    private static String truncate(String s, int max) {
        if (s == null || s.length() <= max) return s;
        return s.substring(0, max) + "…";
    }

    private static void deleteRecursively(Path dir) {
        try (Stream<Path> walk = Files.walk(dir)) {
            walk.sorted(Comparator.reverseOrder()).forEach(p -> {
                try { Files.deleteIfExists(p); } catch (IOException ignored) {}
            });
        } catch (IOException ignored) {}
    }
}
