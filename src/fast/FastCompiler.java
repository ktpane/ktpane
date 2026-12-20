// Loaded in Java source-file mode by the same JDK that compiled the app.
// At most one worker per project. No network listener or user-wide daemon.
import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.StringJoiner;
import java.util.concurrent.ForkJoinPool;
import java.util.function.LongConsumer;

import kotlin.Pair;
import org.jetbrains.kotlin.backend.wasm.ic.WasmICContextWholeWorld;
import org.jetbrains.kotlin.backend.wasm.ic.WasmModuleArtifact;
import org.jetbrains.kotlin.backend.wasm.ic.WasmSrcFileArtifact;
import org.jetbrains.kotlin.cli.common.ExitCode;
import org.jetbrains.kotlin.cli.common.arguments.KotlinWasmCompilerArguments;
import org.jetbrains.kotlin.cli.common.messages.CompilerMessageSeverity;
import org.jetbrains.kotlin.cli.common.messages.CompilerMessageSourceLocation;
import org.jetbrains.kotlin.cli.common.messages.GroupingMessageCollector;
import org.jetbrains.kotlin.cli.common.messages.MessageCollector;
import org.jetbrains.kotlin.cli.common.messages.MessageCollectorKt;
import org.jetbrains.kotlin.cli.common.messages.MessageCollectorWithDiagnosticId;
import org.jetbrains.kotlin.cli.js.KotlinWasmCompiler;
import org.jetbrains.kotlin.cli.js.KotlinWebCompilerBase;
import org.jetbrains.kotlin.cli.pipeline.ArgumentsPipelineArtifact;
import org.jetbrains.kotlin.cli.pipeline.ConfigurationPipelineArtifact;
import org.jetbrains.kotlin.cli.pipeline.PipelineContext;
import org.jetbrains.kotlin.cli.pipeline.web.WasmConfigurationPhase;
import org.jetbrains.kotlin.cli.pipeline.web.WasmIntermediatePipelineArtifact;
import org.jetbrains.kotlin.cli.pipeline.web.WebCliPipeline;
import org.jetbrains.kotlin.cli.pipeline.web.WebIncrementalCachePipelineArtifact;
import org.jetbrains.kotlin.cli.pipeline.web.wasm.KotlinIr2WasmIrCompilerICKt;
import org.jetbrains.kotlin.cli.pipeline.web.wasm.WasmOutputGenerationPipelinePhase;
import org.jetbrains.kotlin.cli.pipeline.web.wasm.WasmWholeWorldIncrementalCachePreparationPipelinePhase;
import org.jetbrains.kotlin.cli.pipeline.web.wasm.WasmWriteOutputsPipelinePhase;
import org.jetbrains.kotlin.com.intellij.openapi.util.Disposer;
import org.jetbrains.kotlin.config.Services;
import org.jetbrains.kotlin.config.phaser.CompilerPhase;
import org.jetbrains.kotlin.config.phaser.NamedCompilerPhase;
import org.jetbrains.kotlin.config.phaser.PhaseConfig;
import org.jetbrains.kotlin.config.phaser.PhaserState;
import org.jetbrains.kotlin.ir.backend.js.ic.CacheUpdater;
import org.jetbrains.kotlin.js.config.JSConfigurationKeysKt;
import org.jetbrains.kotlin.platform.TargetPlatform;
import static org.jetbrains.kotlin.backend.common.phaser.PhaseBuildersKt.then;

final class FastCompiler {
    private static final boolean LOG_TIMINGS = "1".equals(System.getenv("KTPANE_LINK_TIMINGS"));
    private static final boolean LOG_IR = "1".equals(System.getenv("KTPANE_IR_STATS"));

    private static String[] options(String file) throws IOException {
        return Files.readAllLines(Path.of(file), StandardCharsets.UTF_8).toArray(String[]::new);
    }

    // Plan.validate pins the 2.5.0 compiler, plugin and whole-world Wasm mode.
    // Ask that exact compiler for the directory, never guess a version.* name
    // or pick the newest sibling. Only configure the original link, never run it.
    private static Path cacheKey(String[] args) throws ReflectiveOperationException {
        var compiler = new KotlinWasmCompiler();
        var parsed = compiler.createArguments();
        compiler.parseArguments(args, parsed);
        var disposable = Disposer.newDisposable();
        try {
            var messages = new GroupingMessageCollector(MessageCollector.Companion.getNONE(), false, false);
            var input = new ArgumentsPipelineArtifact<>(parsed, Services.EMPTY, disposable,
                    messages, compiler.getDefaultPerformanceManager());
            var config = WasmConfigurationPhase.INSTANCE.executePhase(input).getConfiguration();
            var artifacts = JSConfigurationKeysKt.getArtifactConfigurations(config);
            if (messages.hasErrors() || artifacts.size() != 1) throw new IllegalStateException("Unknown link configuration");
            var context = new WasmICContextWholeWorld(false, false, false, false);
            var cache = new CacheUpdater<>(JSConfigurationKeysKt.getIcCacheDirectory(config),
                    config, artifacts.getFirst(), context, false, false);
            // Kotlin emits a public synthetic accessor in this compiler. If
            // unavailable, use an independent private cache as in alpha.1.
            var root = CacheUpdater.class.getMethod("access$getCacheRootDir$p", CacheUpdater.class);
            return ((File) root.invoke(null, cache)).toPath();
        } finally {
            Disposer.dispose(disposable);
        }
    }

    private static boolean seedDependencies(Path scratch, String[] standard, String[] link) {
        try {
            var target = cacheKey(link);
            if (Files.exists(target, LinkOption.NOFOLLOW_LINKS)) return false;
            var source = cacheKey(standard);
            var guard = source.resolveSibling("cache.guard");
            if (!Files.isDirectory(source, LinkOption.NOFOLLOW_LINKS) || Files.exists(guard)) return false;
            // Application KLIB identity changes. Discard its entire old subtree
            // and let Kotlin validate the other modules during the warm link.
            String app = link[List.of(link).indexOf("-ir-output-name") + 1] + ".klib.";
            Path staged = Files.createDirectory(scratch.resolve("seed"));
            int modules = 0;
            try (var folders = Files.newDirectoryStream(source)) {
                for (var folder : folders) {
                    var name = folder.getFileName();
                    if (!Files.isDirectory(folder, LinkOption.NOFOLLOW_LINKS)) return false;
                    if (name.toString().startsWith(app)) continue;
                    var dest = Files.createDirectory(staged.resolve(name));
                    try (var entries = Files.newDirectoryStream(folder)) {
                        for (var entry : entries) {
                            if (!Files.isRegularFile(entry, LinkOption.NOFOLLOW_LINKS)) return false;
                            Files.copy(entry, dest.resolve(entry.getFileName()), LinkOption.NOFOLLOW_LINKS);
                        }
                    }
                    modules++;
                }
            }
            if (modules == 0 || Files.exists(guard)) return false;
            Files.createDirectories(target.getParent());
            Files.move(staged, target, StandardCopyOption.ATOMIC_MOVE);
            return true;
        } catch (ReflectiveOperationException | IOException | RuntimeException unavailable) {
            System.err.println("Dependency cache unavailable, preparing a private link");
            return false;
        }
    }

    // Only independent per-file reads are parallel. Give the stock linker
    // exactly its original module and file order. Linking mutates symbols, so
    // even unchanged fragments must be deserialized again on the next edit.
    private static final ForkJoinPool reads = new ForkJoinPool(
            Math.min(4, Runtime.getRuntime().availableProcessors()));

    private static WasmIntermediatePipelineArtifact decode(WebIncrementalCachePipelineArtifact<WasmModuleArtifact> input,
                                                            LinkTiming timing) {
        var guard = input.getCacheGuard();
        // As in Kotlin's phase, an interrupted read must leave the guard in place.
        if (guard != null) guard.tryAcquire();
        long beforeDecode = System.nanoTime();
        var files = input.getArtifacts().stream().flatMap(m -> m.getFileArtifacts().stream()).toList();
        var decoded = reads.submit(() -> files.parallelStream()
                .map(file -> new WasmSrcFileArtifact(file.loadIrFragments(), null, false))
                .toList()).join();
        if (LOG_IR) timing.ir.count(files, decoded);
        var ordered = new ArrayList<WasmModuleArtifact>();
        int start = 0;
        for (var module : input.getArtifacts()) {
            int end = start + module.getFileArtifacts().size();
            ordered.add(new WasmModuleArtifact(decoded.subList(start, end)));
            start = end;
        }
        var config = input.getConfiguration();
        long beforeWorld = System.nanoTime();
        var ir = KotlinIr2WasmIrCompilerICKt.compileIncrementallyWholeWorld(ordered, config);
        timing.wholeWorld += System.nanoTime() - beforeWorld;
        timing.decode += beforeWorld - beforeDecode;
        if (guard != null) guard.release();
        return new WasmIntermediatePipelineArtifact(ir, guard, config);
    }

    // Measure the original phases on the pipeline thread. Parallel decode is
    // elapsed time up to the join and reordering, never the sum of worker times.
    private static <I, O> CompilerPhase<PipelineContext, I, O> timed(
            CompilerPhase<PipelineContext, I, O> phase, LongConsumer record) {
        if (!LOG_TIMINGS) return phase;
        return new CompilerPhase<>() {
            @Override public O invoke(PhaseConfig config, PhaserState state, PipelineContext context, I input) {
                long start = System.nanoTime();
                O result = phase.invoke(config, state, context, input);
                record.accept(System.nanoTime() - start);
                return result;
            }

            @Override public List<Pair<Integer, NamedCompilerPhase<PipelineContext, ?, ?>>> getNamedSubphases(int depth) {
                return phase.getNamedSubphases(depth);
            }
        };
    }

    // Kotlin 2.5.0's WebIncrementalCachePreparationPipelinePhase reports
    // CacheUpdater.stopwatchLastLaps via LOGGING before the printing collector
    // filters verbose output. Each lap uses nanoTime but is truncated to whole
    // milliseconds. Collect only these labels, never paths or diagnostic text.
    private record IcCollector(MessageCollector delegate, LinkTiming timing)
            implements MessageCollectorWithDiagnosticId {
        @Override public void clear() { delegate.clear(); }
        @Override public boolean hasErrors() { return delegate.hasErrors(); }

        @Override public void report(CompilerMessageSeverity severity, String message,
                                     CompilerMessageSourceLocation location, String diagnosticId) {
            if (LOG_IR && severity == CompilerMessageSeverity.LOGGING) timing.ir.diagnostic(message);
            if (LOG_TIMINGS && severity == CompilerMessageSeverity.LOGGING && message.endsWith("ms")) {
                int colon = message.lastIndexOf(':');
                if (colon > 0) {
                    String key = lapKey(message.substring(0, colon).strip());
                    if (key != null) {
                        try {
                            int ms = Integer.parseInt(message.substring(colon + 1, message.length() - 2).strip());
                            if (ms >= 0) timing.laps.merge(key, (long) ms, Long::sum);
                        } catch (NumberFormatException ignored) {
                            // A diagnostic format change must never fail the build.
                        }
                    }
                }
            }
            MessageCollectorKt.report(delegate, severity, message, location, diagnosticId);
        }

        private static String lapKey(String label) {
            // Fold repeated dependency passes into graph work and IR reloads.
            if (label.startsWith("Dependencies (")) {
                int split = label.indexOf(") - ");
                if (split < 0) return null;
                return switch (label.substring(split + 4)) {
                    case "updating a dependency graph",
                         "collecting files with updated exports and imports",
                         "collecting exported signatures for files with updated exports and imports",
                         "collecting files that contain updated stubbed symbols" -> "deps";
                    case "loading and linking IR for files with modified exports and imports" -> "deps_ir";
                    default -> null;
                };
            }
            return switch (label) {
                case "Loading klib dependencies" -> "klibs";
                case "Modified files - checking hashes and collecting" -> "hashes";
                case "Modified files - collecting exported signatures" -> "signatures";
                case "Modified files - loading and linking IR" -> "dirty_ir";
                case "Loading and linking all IR" -> "all_ir";
                case "Processing IR - initializing the compiler" -> "init";
                case "Processing IR - updating intrinsics and builtins dependencies" -> "intrinsics";
                case "Incremental cache - building artifacts" -> "artifacts";
                case "Processing IR - lowering" -> "lowering";
                case "Processing IR - generating program fragments" -> "fragments";
                case "Incremental cache - committing artifacts" -> "commit";
                default -> null;
            };
        }
    }

    // Kotlin 2.5 marks freshly generated fragments on the original artifact.
    // All decoded wrappers appear modified, even when loaded from a cache.
    // Count definitions in rebuilt fragments, not signatures whose ABI changed.
    private static final class IrStats {
        final StringJoiner dirty = new StringJoiner(",", "[", "]");
        int total, rebuilt, functions, globals;

        void diagnostic(String message) {
            int start = message.indexOf(") file [");
            if (start < 0 || !message.endsWith(")")) return;
            int end = message.indexOf("]: (", start + 8);
            if (end < 0) return;
            // Only emit sanitized basenames and IC reasons on explicit opt-in.
            String name = message.substring(start + 8, end).replaceAll("[^a-zA-Z0-9._-]", "_");
            String reason = message.substring(end + 4, message.length() - 1).replaceAll("[^a-z, ]", "_");
            dirty.add("{\"file\":\"" + name + "\",\"reason\":\"" + reason + "\"}");
        }

        void count(List<WasmSrcFileArtifact> files, List<WasmSrcFileArtifact> decoded) {
            total = files.size();
            for (int i = 0; i < total; i++) {
                if (!files.get(i).isModified()) continue;
                rebuilt++;
                var declarations = decoded.get(i).loadIrFragments().getMainFragment().getDefinedDeclarations();
                functions += declarations.getDefinedFunctions().size();
                globals += declarations.getDefinedGlobalFields().size();
            }
        }

        void report(String kind) {
            System.err.println("KTPANE_IR {\"kind\":\"" + kind + "\",\"files\":" + dirty
                    + ",\"total\":" + total + ",\"rebuilt\":" + rebuilt
                    + ",\"functions\":" + functions + ",\"globals\":" + globals + "}");
        }
    }

    private static final class LinkTiming {
        long config, cache, decode, wholeWorld, generate, write;
        final IrStats ir = LOG_IR ? new IrStats() : null;
        final Map<String, Long> laps = LOG_TIMINGS ? new LinkedHashMap<>() : Map.of();

        private static double ms(long nanos) {
            // Truncate to microseconds so truncating link_ms to an integer
            // always agrees with the original whole-millisecond OK response.
            return (nanos / 1_000L) / 1_000.0;
        }

        void report(String kind, long total, long seed) {
            if (LOG_IR) ir.report(kind);
            if (!LOG_TIMINGS) return;
            // Other includes CLI setup, phase dispatch, guards and disposal.
            // Dependency seeding precedes the link. Never charge it twice.
            long other = total - config - cache - decode - wholeWorld - generate - write;
            // ic_ms is a partial breakdown of cache_ms. Omit missing laps.
            var ic = new StringJoiner(",", "{", "}");
            laps.forEach((key, value) -> ic.add("\"" + key + "\":" + value));
            System.err.println(String.format(Locale.ROOT,
                    "KTPANE_LINK {\"kind\":\"%s\",\"config_ms\":%.3f,\"cache_ms\":%.3f,"
                    + "\"decode_ms\":%.3f,\"whole_world_ms\":%.3f,\"generate_ms\":%.3f,"
                    + "\"write_ms\":%.3f,\"other_ms\":%.3f,\"link_ms\":%.3f,\"seed_ms\":%.3f,\"ic_ms\":%s}",
                    kind, ms(config), ms(cache), ms(decode), ms(wholeWorld), ms(generate),
                    ms(write), ms(other), ms(total), ms(seed), ic));
        }
    }

    private static final class Linker extends KotlinWebCompilerBase<KotlinWasmCompilerArguments> {
        final LinkTiming timing = new LinkTiming();

        @Override public TargetPlatform getPlatform() { return new KotlinWasmCompiler().getPlatform(); }
        @Override public String executableScriptFileName() { return "kotlinc-wasm"; }
        @Override public KotlinWasmCompilerArguments createArguments() { return new KotlinWasmCompilerArguments(); }

        @Override protected ExitCode doExecutePhased(KotlinWasmCompilerArguments args, Services services,
                                                       MessageCollector collector) {
            return new WebCliPipeline<KotlinWasmCompilerArguments>(getDefaultPerformanceManager()) {
                @Override public CompilerPhase<PipelineContext, ArgumentsPipelineArtifact<KotlinWasmCompilerArguments>,
                        ConfigurationPipelineArtifact> getWebConfigurationPhase() {
                    return WasmConfigurationPhase.INSTANCE::invoke;
                }

                @Override public CompilerPhase<PipelineContext, ArgumentsPipelineArtifact<KotlinWasmCompilerArguments>, ?>
                        createCodeGenerationPhase(KotlinWasmCompilerArguments input) {
                    CompilerPhase<PipelineContext, WebIncrementalCachePipelineArtifact<WasmModuleArtifact>,
                            WasmIntermediatePipelineArtifact> parallel = (phase, state, ctx, cache) -> decode(cache, timing);
                    var prepare = then(timed(getWebConfigurationPhase(), n -> timing.config += n),
                            timed(WasmWholeWorldIncrementalCachePreparationPipelinePhase.INSTANCE, n -> timing.cache += n));
                    // Kotlin 2.5 does the final symbol linking (linkWasmIr),
                    // Wasm encoding and JS generation inside this single phase.
                    var output = then(then(prepare, parallel),
                            timed(WasmOutputGenerationPipelinePhase.INSTANCE, n -> timing.generate += n));
                    return then(output, timed(WasmWriteOutputsPipelinePhase.INSTANCE, n -> timing.write += n));
                }
            }.execute(args, services, LOG_TIMINGS || LOG_IR ? new IcCollector(collector, timing) : collector);
        }
    }

    public static void main(String[] args) throws Exception {
        PrintStream protocol = System.out;
        System.setOut(System.err);
        var input = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.US_ASCII));
        if (args.length == 4) {
            // Discard this KLIB and any speculative source diagnostics. Only
            // the authoritative build may report errors or enable linking.
            long started = System.nanoTime();
            try (var sink = new PrintStream(java.io.OutputStream.nullOutputStream())) {
                var result = new KotlinWasmCompiler().exec(sink, options(args[3]));
                if (result != ExitCode.OK && result != ExitCode.COMPILATION_ERROR) return;
            }
            if (LOG_TIMINGS) System.err.println("KTPANE_PRECOMPILE " + (System.nanoTime() - started) / 1_000_000);
            if (!"warm".equals(input.readLine())) return;
        }
        String[] compile = options(args[0]);
        String[] link = options(args[1]);
        if (args.length >= 3) {
            long started = System.nanoTime();
            boolean seeded = seedDependencies(Path.of(args[2]).getParent(), options(args[2]), link);
            // The original KLIB was copied before launch. No application
            // sources are read while the editor may be saving the first edit.
            long start = System.nanoTime();
            var linker = new Linker();
            ExitCode code = linker.exec(System.err, link);
            long linked = System.nanoTime();
            if (code != ExitCode.OK) throw new IllegalStateException("Warmup failed: " + code);
            linker.timing.report("warmup", linked - start, start - started);
            protocol.println(seeded ? "SEEDED" : "WARM");
        }
        while ("build".equals(input.readLine())) {
            long start = System.nanoTime();
            ExitCode code = new KotlinWasmCompiler().exec(System.err, compile);
            if (code == ExitCode.COMPILATION_ERROR) {
                protocol.println("SOURCE_ERROR");
                continue;
            }
            if (code != ExitCode.OK) throw new IllegalStateException("Compile failed: " + code);
            long compiled = System.nanoTime();
            var linker = new Linker();
            code = linker.exec(System.err, link);
            if (code != ExitCode.OK) throw new IllegalStateException("Link failed: " + code);
            long linked = System.nanoTime();
            linker.timing.report("edit", linked - compiled, 0);
            protocol.println("OK " + (compiled - start) / 1_000_000 + " " + (linked - compiled) / 1_000_000);
        }
    }
}
