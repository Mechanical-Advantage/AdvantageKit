// Copyright (c) 2021-2026 Littleton Robotics
// http://github.com/Mechanical-Advantage
//
// Use of this source code is governed by a BSD
// license that can be found in the LICENSE file
// at the root directory of this project.

package org.littletonrobotics.junction;

import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.tree.NewClassTree;
import com.sun.source.tree.Tree;
import com.sun.source.util.JavacTask;
import com.sun.source.util.TaskEvent;
import com.sun.source.util.TaskListener;
import com.sun.source.util.TreePath;
import com.sun.source.util.TreeScanner;
import com.sun.source.util.Trees;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.lang.model.element.TypeElement;
import javax.lang.model.util.Elements;
import javax.lang.model.util.Types;
import javax.tools.Diagnostic;

/**
 * Checks that classes with AdvantageKit alternatives (e.g. LoggedMechanism2d) are used instead of
 * their non-logged counterparts.
 */
public class LoggedUsageChecker implements TaskListener {
  private final JavacTask task;
  private final Set<CompilationUnitTree> visitedCUs = new HashSet<>();
  private final Types types;
  private final Elements elements;

  public static final String SUPPRESSION_KEY = "Akit.LoggedUsage";

  public LoggedUsageChecker(JavacTask task) {
    this.task = task;
    types = task.getTypes();
    elements = task.getElements();
  }

  @Override
  public void finished(TaskEvent e) {
    // We override `finished` instead of `started` because we want to run after the
    // ANALYZE attribution phase has completed and assigned types to elements in the
    // AST
    // Track the visited CUs to avoid re-processing the same CU multiple times when
    // we call
    // `Trees.getElement()` on a tree path.
    if (e.getKind() == TaskEvent.Kind.ANALYZE && visitedCUs.add(e.getCompilationUnit())) {
      e.getCompilationUnit().accept(new Scanner(e.getCompilationUnit()), null);
    }
  }

  private final class Scanner extends TreeScanner<Void, Void> {
    protected final CompilationUnitTree root;
    protected final Trees trees;
    protected static final Map<String, String> UNLOGGED_CLASSES =
        Map.of(
            "org.wpilib.smartdashboard.Mechanism2d",
            "LoggedMechanism2d",
            "org.wpilib.smartdashboard.MechanismLigament2d",
            "LoggedMechanismLigament2d",
            "org.wpilib.smartdashboard.MechanismRoot2d",
            "LoggedMechanismRoot2d",
            "org.wpilib.framework.TimedRobot",
            "LoggedRobot",
            "org.wpilib.framework.OpModeRobot",
            "LoggedOpModeRobot");

    Scanner(CompilationUnitTree compilationUnit) {
      this.root = compilationUnit;
      this.trees = Trees.instance(LoggedUsageChecker.this.task);
    }

    @Override
    // Visits constructors to figure out if one instantiates a class not supported
    // by AdvantageKit
    public Void visitNewClass(NewClassTree node, Void unused) {
      var path = trees.getPath(root, node);

      // Checks that the check is not suppressed, that the constructor's identifier is
      // a type element (should always be true), and that the type element shouldn't
      // be logged
      if (!hasSuppression(trees, path, LoggedUsageChecker.SUPPRESSION_KEY)
          && trees.getElement(trees.getPath(root, node.getIdentifier()))
              instanceof TypeElement type) {
        for (var entry : UNLOGGED_CLASSES.entrySet()) {
          if (types.isAssignable(type.asType(), elements.getTypeElement(entry.getKey()).asType())) {
            printError(
                "Used WPILib class "
                    + type.getSimpleName()
                    + ", which is not supported by AdvantageKit. Please use "
                    + entry.getValue()
                    + " instead.",
                node,
                SUPPRESSION_KEY);
          }
        }
      }

      return super.visitNewClass(node, unused);
    }

    protected void printError(CharSequence message, Tree tree, CharSequence suppression) {
      trees.printMessage(Diagnostic.Kind.ERROR, buildFullMessage(message, suppression), tree, root);
    }

    private static String buildFullMessage(CharSequence message, CharSequence suppression) {
      StringBuilder builder =
          new StringBuilder(120)
              .append("[AdvantageKit]")
              .append(' ')
              .append(normalizeMessage(message));

      if (suppression != null) {
        builder
            .append(" If this is intentional, the error may be silenced with @SuppressWarnings(\"")
            .append(suppression)
            .append("\")");
      }

      return builder.toString();
    }

    /**
     * Normalizes the message by appending a period if the message does not already end with a
     * punctuation mark.
     *
     * @param input The message to normalize.
     * @return The normalized message.
     */
    private static CharSequence normalizeMessage(CharSequence input) {
      if (input.isEmpty()) {
        return input;
      }

      return switch (input.charAt(input.length() - 1)) {
        case '.', '!', '?' -> input;
        default -> input + ".";
      };
    }
  }

  /**
   * Checks if the given tree has a suppression annotation for at least one of the given keys. The
   * "all" suppression key is automatically included.
   *
   * @param trees The tree utils to use to loop up elements.
   * @param tree The tree to the node to check for suppressions.
   * @param suppressionKeys The suppression keys to check for.
   * @return True if the tree has a suppression annotation for at least one of the given keys or
   *     "all". False otherwise
   */
  public static boolean hasSuppression(Trees trees, TreePath tree, String... suppressionKeys) {
    TreePath currentPath = tree;
    Set<String> suppressionKeysSet = new HashSet<>(List.of(suppressionKeys));
    suppressionKeysSet.add("all");

    while (currentPath != null) {
      var element = trees.getElement(currentPath);
      currentPath = currentPath.getParentPath();

      if (element == null) {
        continue;
      }

      var suppression = element.getAnnotation(SuppressWarnings.class);
      if (suppression == null) {
        continue;
      }

      for (String key : suppression.value()) {
        if (suppressionKeysSet.contains(key)) {
          return true;
        }
      }
    }

    // No suppression annotations found on the element or any parent element.
    return false;
  }
}
