package me.salzinger.intellij.coco.action;

import Coco.IntellijCocoRunner;
import com.intellij.codeInsight.daemon.impl.HighlightInfo;
import com.intellij.compiler.CompilerMessageImpl;
import com.intellij.compiler.ProblemsView;
import com.intellij.notification.NotificationGroupManager;
import com.intellij.notification.NotificationType;
import com.intellij.openapi.actionSystem.ActionUpdateThread;
import com.intellij.openapi.actionSystem.AnAction;
import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.actionSystem.PlatformDataKeys;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.application.ReadAction;
import com.intellij.openapi.compiler.CompilerMessage;
import com.intellij.openapi.compiler.CompilerMessageCategory;
import com.intellij.openapi.editor.Document;
import com.intellij.openapi.fileEditor.FileDocumentManager;
import com.intellij.openapi.fileEditor.OpenFileDescriptor;
import com.intellij.openapi.module.Module;
import com.intellij.openapi.module.ModuleUtil;
import com.intellij.openapi.progress.ProgressIndicator;
import com.intellij.openapi.progress.Task;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.roots.ContentEntry;
import com.intellij.openapi.roots.JavaProjectRootsUtil;
import com.intellij.openapi.roots.ModuleRootManager;
import com.intellij.openapi.roots.SourceFolder;
import com.intellij.openapi.vfs.LocalFileSystem;
import com.intellij.openapi.vfs.VfsUtil;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.openapi.wm.ToolWindow;
import com.intellij.openapi.wm.ToolWindowManager;
import com.intellij.psi.PsiDocumentManager;
import com.intellij.psi.PsiFile;
import com.intellij.psi.PsiManager;
import com.intellij.util.containers.ContainerUtil;
import me.salzinger.intellij.coco.java.CocoJavaUtil;
import me.salzinger.intellij.coco.psi.CocoFile;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.jps.model.java.JavaModuleSourceRootTypes;
import org.jetbrains.jps.model.java.JavaSourceRootProperties;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.stream.Stream;

/**
 * Created by Thomas on 29/12/2014.
 */
public class CocoRAction extends AnAction {
    /** Registered in java-support.xml */
    private static final String NOTIFICATION_GROUP_ID = "Coco/R Compiler";
    private static final String PARSER_FRAME = "Parser.frame";
    private static final String SCANNER_FRAME = "Scanner.frame";
    private static final Object GENERATOR_LOCK = new Object();

    @NotNull
    private static List<CocoFile> getFiles(@NotNull AnActionEvent e) {
        final Project project = getEventProject(e);
        final VirtualFile[] files = e.getData(PlatformDataKeys.VIRTUAL_FILE_ARRAY);
        if (project == null || files == null) return Collections.emptyList();
        final PsiManager manager = PsiManager.getInstance(project);
        return ContainerUtil.mapNotNull(files, file -> {
            final PsiFile psiFile = manager.findFile(file);
            return psiFile instanceof CocoFile ? (CocoFile) psiFile : null;
        });
    }

    public void actionPerformed(AnActionEvent e) {
        final Project project = getEventProject(e);
        final List<CocoFile> cocoFiles = getFiles(e);
        if (project == null || cocoFiles.isEmpty()) {
            // do nothing if no grammar was selected
            return;
        }

        // ensure all changes are actually persisted to the file system
        PsiDocumentManager.getInstance(project).commitAllDocuments();
        FileDocumentManager.getInstance().saveAllDocuments();

        new Task.Backgroundable(project, "Running Coco/R") {
            @Override
            public void run(@NotNull ProgressIndicator indicator) {
                final UUID executionId = UUID.randomUUID();
                for (CocoFile file : cocoFiles) {
                    indicator.checkCanceled();
                    CocoRAction.this.run(file, executionId, indicator);
                }
            }
        }.queue();
    }

    private void run(@NotNull CocoFile file, @NotNull UUID executionId, @NotNull ProgressIndicator indicator) {
        final Project project = file.getProject();

        final GeneratorInput input = ReadAction.nonBlocking(() -> findInput(file))
                .inSmartMode(project)
                .expireWith(project)
                .executeSynchronously();

        final List<String> missingFrames = findMissingFrames(input.frameDir());
        if (!missingFrames.isEmpty()) {
            notifyError(project, String.join(" and ", missingFrames) + " not found!");
            return;
        }

        indicator.setText("Running Coco/R on " + input.file().getName());
        final CocoCompilerContext context = generate(project, input, executionId);

        final VirtualFile outputDir = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(input.outputDir());
        if (outputDir != null) {
            VfsUtil.markDirtyAndRefresh(false, true, true, outputDir);

            // errors in the grammar leave an older parser unchanged
            if (context.getErrorsCount() == 0) {
                indicator.setText("Analyzing generated parser code");
                addJavaErrors(context, file, outputDir);
            }
        }

        ApplicationManager.getApplication().invokeLater(() -> showProblems(context), project.getDisposed());
    }

    private void addJavaErrors(CocoCompilerContext context, CocoFile file, VirtualFile outputDir) {
        final Project project = file.getProject();
        final VirtualFile parserFile = outputDir.findChild("Parser.java");
        if (parserFile == null) {
            return;
        }

        final List<HighlightInfo> javaErrors = CocoJavaUtil.INSTANCE.analyzeJavaErrors(file, parserFile);

        ReadAction.runBlocking(() -> {
            final Document document = FileDocumentManager.getInstance().getDocument(parserFile);
            if (document == null) {
                return;
            }
            for (HighlightInfo javaError : javaErrors) {
                final int startOffset = javaError.getStartOffset();
                final int lineNumber = document.getLineNumber(startOffset);
                context.getCompilerMessages().add(new CompilerMessageImpl(
                        project,
                        CompilerMessageCategory.ERROR,
                        javaError.getDescription(),
                        parserFile,
                        lineNumber + 1,
                        startOffset - document.getLineStartOffset(lineNumber) + 1,
                        new OpenFileDescriptor(project, parserFile, startOffset)
                ));
            }
        });
    }

    @NotNull
    private List<SourceFolder> getGeneratedSourceFolders(@NotNull CocoFile file) {
        final Module module = ModuleUtil.findModuleForFile(file.getVirtualFile(), file.getProject());
        if (module != null) {
            final List<SourceFolder> sourceFolders = new ArrayList<>();

            for (final ContentEntry entry : ModuleRootManager.getInstance(module).getContentEntries()) {
                for (final SourceFolder folder : entry.getSourceFolders()) {
                    final JavaSourceRootProperties properties = folder.getJpsElement().getProperties(JavaModuleSourceRootTypes.SOURCES);
                    if (properties != null && properties.isForGeneratedSources()) {
                        sourceFolders.add(folder);
                    }
                }
            }
            return sourceFolders;
        }

        return Collections.emptyList();
    }

    /**
     * Finds the closest parent directory with at least one of the frame files.
     */
    @Nullable
    private VirtualFile findFrameDirectory(@NotNull final VirtualFile grammar) {
        VirtualFile directory = grammar.getParent();
        while (directory != null
                && directory.findChild(PARSER_FRAME) == null
                && directory.findChild(SCANNER_FRAME) == null) {
            directory = directory.getParent();
        }
        return directory;
    }

    @NotNull
    private List<String> findMissingFrames(@Nullable final Path frameDir) {
        return Stream.of(PARSER_FRAME, SCANNER_FRAME)
                .filter(frame -> frameDir == null || !Files.exists(frameDir.resolve(frame)))
                .toList();
    }

    /**
     * Everything that has to be looked up in the project before running Coco/R.
     */
    private record GeneratorInput(VirtualFile file, @Nullable Path frameDir, Path outputDir, @Nullable String packageName) {
    }

    @NotNull
    private GeneratorInput findInput(@NotNull CocoFile file) {
        final VirtualFile virtualFile = file.getVirtualFile();
        final VirtualFile frameDir = findFrameDirectory(virtualFile);
        final String packageName = CocoJavaUtil.INSTANCE.getTargetPackage(file).orElse(null);
        final Optional<VirtualFile> sourceRoot = getGeneratedSourceFolders(file)
                .stream()
                .map(SourceFolder::getFile)
                .filter(Objects::nonNull)
                .findFirst()
                .or(() -> JavaProjectRootsUtil.getSuitableDestinationSourceRoots(file.getProject())
                        .stream()
                        .findFirst());

        Path outputDir = sourceRoot.orElse(virtualFile.getParent()).toNioPath();
        if (sourceRoot.isPresent() && packageName != null) {
            outputDir = outputDir.resolve(packageName.replace('.', '/'));
        }
        return new GeneratorInput(virtualFile, frameDir == null ? null : frameDir.toNioPath(), outputDir, packageName);
    }

    @NotNull
    private CocoCompilerContext generate(@NotNull Project project, @NotNull GeneratorInput input, @NotNull UUID executionId) {
        final CocoCompilerContext context = new CocoCompilerContext(project, input.file(), executionId);
        // several grammars can have the same output directory
        synchronized (GENERATOR_LOCK) {
            try {
                Files.createDirectories(input.outputDir());
                IntellijCocoRunner.run(input.file().toNioPath(), input.frameDir(), input.outputDir(), input.packageName(), context);
            } catch (IOException e) {
                context.addCompilerMessage(CompilerMessageCategory.ERROR, "Cannot write generated code: " + e.getMessage());
            }
        }
        return context;
    }

    private void showProblems(final CocoCompilerContext context) {
        final Project project = context.getProject();
        if (project != null && !project.isDisposed()) {
            final ProblemsView view = ProblemsView.getInstance(project);
            final UUID executionId = context.getExecutionId();

            view.clearOldMessages(null, executionId);

            final List<CompilerMessage> compilerMessages = context.getCompilerMessages();

            compilerMessages
                    .forEach(message -> view.addMessage(message, executionId));

            final VirtualFile inputFile = context.getInputFile();
            String statusMessage = "Coco/R Compiler for '" + inputFile.getName() + "'  completed";
            CompilerMessageCategory category = CompilerMessageCategory.INFORMATION;

            if (context.getErrorsCount() != 0) {
                statusMessage += " with " + context.getErrorsCount() + " errors and " + context.getWarningsCount() + " warnings";
                category = CompilerMessageCategory.ERROR;
            } else if (context.getWarningsCount() != 0) {
                statusMessage += " with " + context.getWarningsCount() + " warnings";
                category = CompilerMessageCategory.WARNING;
            } else {
                statusMessage += " successfully";
            }

            view.addMessage(new CompilerMessageImpl(project, category, statusMessage), executionId);

            if (category != CompilerMessageCategory.INFORMATION) {
                final ToolWindow toolWindow = ToolWindowManager.getInstance(project).getToolWindow("Problems");
                if (toolWindow != null) {
                    toolWindow.activate(null);
                }
            }
        }
    }

    @Override
    public @NotNull ActionUpdateThread getActionUpdateThread() {
        return ActionUpdateThread.BGT;
    }

    @Override
    public void update(AnActionEvent e) {
        List<CocoFile> files = getFiles(e);
        e.getPresentation().setEnabledAndVisible(!files.isEmpty());
    }

    private void notifyError(@NotNull final Project project, @NotNull final String message) {
        NotificationGroupManager.getInstance()
                .getNotificationGroup(NOTIFICATION_GROUP_ID)
                .createNotification(message, NotificationType.ERROR)
                .notify(project);
    }
}
