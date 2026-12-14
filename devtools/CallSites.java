import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.MemberReferenceTree;
import com.sun.source.tree.MemberSelectTree;
import com.sun.source.tree.MethodInvocationTree;
import com.sun.source.util.JavacTask;
import com.sun.source.util.SourcePositions;
import com.sun.source.util.TreePath;
import com.sun.source.util.TreePathScanner;
import com.sun.source.util.Trees;

import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.TypeElement;
import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Finds attributed call sites of {@code Owner#name} methods. Run as {@code java CallSites.java}.
 * <pre>
 * --classpath FILE|PATH   file with one entry per line / ':'-joined entries
 * --rows FILE             one {@code pkg.Owner#method} per line
 * --out FILE              TSV: path owner#name recvStart recvEnd nameStart nameEnd open close hasArgs
 * SRC_DIR...              source roots
 * </pre>
 * Offsets are char offsets into the file. Method references: path key REF qualStart qualEnd nameStart nameEnd T|B (T = type-qualified, B = bound receiver). Unattributed
 * calls (unresolved symbols) are invisible; the count of error diagnostics is printed so a caller can tell.
 */
public final class CallSites {
    public static void main(String[] args) throws IOException {
        String cp = "";
        Path rowsFile = null, out = null;
        List<Path> roots = new ArrayList<>();
        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--classpath" -> cp = args[++i];
                case "--rows" -> rowsFile = Path.of(args[++i]);
                case "--out" -> out = Path.of(args[++i]);
                default -> roots.add(Path.of(args[i]));
            }
        }
        if (rowsFile == null || out == null || roots.isEmpty()) {
            System.err.println("usage: CallSites --classpath FILE|PATH --rows FILE --out FILE SRC_DIR...");
            System.exit(2);
        }
        Path cpPath = Path.of(cp);
        if (!cp.isEmpty() && Files.isRegularFile(cpPath)) {
            cp = String.join(":", Files.readAllLines(cpPath).stream().map(String::trim).filter(s -> !s.isEmpty()).toList());
        }
        Set<String> rows = new HashSet<>(Files.readAllLines(rowsFile).stream().map(String::trim)
                .filter(s -> !s.isEmpty() && !s.startsWith("#")).toList());

        List<Path> files = new ArrayList<>();
        for (Path r : roots) {
            if (!Files.isDirectory(r)) continue;
            try (Stream<Path> s = Files.walk(r)) {
                s.filter(p -> p.toString().endsWith(".java")).forEach(files::add);
            }
        }
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        DiagnosticCollector<JavaFileObject> diags = new DiagnosticCollector<>();
        StandardJavaFileManager fm = compiler.getStandardFileManager(diags, null, StandardCharsets.UTF_8);
        List<String> opts = new ArrayList<>(List.of("-proc:none", "-XDshould-stop.ifError=FLOW", "-Xmaxerrs", "1000000", "-nowarn"));
        if (!cp.isEmpty()) {
            opts.add("-classpath");
            opts.add(cp);
        }
        JavacTask task = (JavacTask) compiler.getTask(null, fm, diags, opts, null, fm.getJavaFileObjectsFromPaths(files));
        Iterable<? extends CompilationUnitTree> units = task.parse();
        task.analyze();
        Trees trees = Trees.instance(task);
        SourcePositions pos = trees.getSourcePositions();

        List<String> lines = new ArrayList<>();
        for (CompilationUnitTree cu : units) {
            Path file = Path.of(cu.getSourceFile().toUri());
            new TreePathScanner<Void, Void>() {
                @Override
                public Void visitMethodInvocation(MethodInvocationTree n, Void v) {
                    String key = key(trees.getElement(new TreePath(getCurrentPath(), n.getMethodSelect())));
                    if (key != null && rows.contains(key) && n.getMethodSelect() instanceof MemberSelectTree ms) {
                        ExpressionTree recv = ms.getExpression();
                        long nameEnd = pos.getEndPosition(cu, ms);
                        long nameStart = nameEnd - ms.getIdentifier().length();
                        long open = nameEnd;
                        CharSequence text;
                        try {
                            text = cu.getSourceFile().getCharContent(true);
                        } catch (IOException e) {
                            throw new RuntimeException(e);
                        }
                        while (open < text.length() && text.charAt((int) open) != '(') open++;
                        long close = pos.getEndPosition(cu, n) - 1;
                        lines.add(String.join("\t", file.toString(), key, "" + pos.getStartPosition(cu, recv),
                                "" + pos.getEndPosition(cu, recv), "" + nameStart, "" + nameEnd, "" + open, "" + close,
                                n.getArguments().isEmpty() ? "0" : "1"));
                    }
                    return super.visitMethodInvocation(n, v);
                }

                @Override
                public Void visitMemberReference(MemberReferenceTree n, Void v) {
                    String key = key(trees.getElement(getCurrentPath()));
                    if (key != null && rows.contains(key)) {
                        ExpressionTree q = n.getQualifierExpression();
                        Element qe = trees.getElement(new TreePath(getCurrentPath(), q));
                        boolean type = qe instanceof TypeElement;
                        long nameEnd = pos.getEndPosition(cu, n);
                        lines.add(String.join("\t", file.toString(), key, "REF", "" + pos.getStartPosition(cu, q),
                                "" + pos.getEndPosition(cu, q), "" + (nameEnd - n.getName().length()), "" + nameEnd,
                                type ? "T" : "B"));
                    }
                    return super.visitMemberReference(n, v);
                }
            }.scan(cu, null);
        }
        Files.write(out, lines, StandardCharsets.UTF_8);
        long errors = diags.getDiagnostics().stream().filter(d -> d.getKind() == Diagnostic.Kind.ERROR).count();
        PrintWriter w = new PrintWriter(System.out);
        w.println(lines.size() + " site(s) in " + files.size() + " file(s); " + errors + " error diagnostic(s)");
        w.flush();
    }

    private static String key(Element e) {
        if (e == null || e.getKind() != ElementKind.METHOD || !(e instanceof ExecutableElement)) return null;
        Element owner = e.getEnclosingElement();
        return owner instanceof TypeElement t ? t.getQualifiedName() + "#" + e.getSimpleName() : null;
    }
}
