package Coco;

import com.intellij.openapi.compiler.CompilerMessageCategory;
import me.salzinger.intellij.coco.action.CocoCompilerContext;

/**
 * Collects the messages of Coco/R instead of printing them.
 * <p>
 * Coco/R only generates code if {@link #count} is zero, so all errors have to be counted.
 */
public class IntellijCocoErrorAdapter extends Errors {
    private final CocoCompilerContext context;

    public IntellijCocoErrorAdapter(final CocoCompilerContext context) {
        this.context = context;
    }

    /**
     * Called by {@link Errors} for syntax and semantic errors with a position, which it also counts.
     */
    @Override
    protected void printMsg(int line, int column, String message) {
        context.addCompilerMessage(CompilerMessageCategory.ERROR, message, line, column);
    }

    @Override
    public void SemErr(String error) {
        count++;
        context.addCompilerMessage(CompilerMessageCategory.ERROR, error);
    }

    @Override
    public void Warning(int line, int column, String warning) {
        context.addCompilerMessage(CompilerMessageCategory.WARNING, warning, line, column);
    }

    @Override
    public void Warning(String warning) {
        context.addCompilerMessage(CompilerMessageCategory.WARNING, warning);
    }
}
