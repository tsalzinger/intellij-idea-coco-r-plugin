package Coco;

import com.intellij.openapi.compiler.CompilerMessageCategory;
import me.salzinger.intellij.coco.action.CocoCompilerContext;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Path;

/**
 * Runs Coco/R in the same way as its main class. It is in this package, because {@link FatalError} is not public.
 */
public final class IntellijCocoRunner {
    private IntellijCocoRunner() {
    }

    public static void run(@NotNull Path grammar, @NotNull Path frameDir, @NotNull Path outputDir,
                           @Nullable String packageName, @NotNull CocoCompilerContext context) {
        final String sourceDir = grammar.getParent().toString();
        try {
            final Parser parser = new Parser(new Scanner(grammar.toString()));
            parser.errors = new IntellijCocoErrorAdapter(context);
            parser.trace = new Trace(sourceDir);
            parser.tab = new Tab(parser);
            parser.dfa = new DFA(parser);
            parser.pgen = new ParserGen(parser);

            parser.tab.srcName = grammar.toString();
            parser.tab.srcDir = sourceDir;
            parser.tab.nsName = packageName;
            parser.tab.frameDir = frameDir.toString();
            parser.tab.outDir = outputDir.toString();

            try {
                parser.Parse();
            } finally {
                parser.trace.Close();
            }
        } catch (FatalError e) {
            context.addCompilerMessage(CompilerMessageCategory.ERROR, e.getMessage());
        }
    }
}
