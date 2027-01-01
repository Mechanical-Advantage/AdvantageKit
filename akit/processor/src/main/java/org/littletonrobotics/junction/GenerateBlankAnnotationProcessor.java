// Copyright (c) 2021-2026 Littleton Robotics
// http://github.com/Mechanical-Advantage
//
// Use of this source code is governed by a BSD
// license that can be found in the LICENSE file
// at the root directory of this project.

package org.littletonrobotics.junction;

import com.squareup.javapoet.AnnotationSpec;
import com.squareup.javapoet.JavaFile;
import com.squareup.javapoet.MethodSpec;
import com.squareup.javapoet.TypeName;
import com.squareup.javapoet.TypeSpec;
import com.squareup.javapoet.TypeVariableName;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import javax.annotation.processing.AbstractProcessor;
import javax.annotation.processing.Generated;
import javax.annotation.processing.RoundEnvironment;
import javax.lang.model.SourceVersion;
import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.Modifier;
import javax.lang.model.element.TypeElement;
import javax.lang.model.element.TypeParameterElement;
import javax.lang.model.type.DeclaredType;
import javax.lang.model.type.ExecutableType;
import javax.lang.model.type.TypeKind;
import javax.lang.model.type.TypeMirror;
import javax.lang.model.util.Elements;
import javax.lang.model.util.Types;
import javax.tools.Diagnostic;

public class GenerateBlankAnnotationProcessor extends AbstractProcessor {
  private static final String ANNOTATION_NAME = "org.littletonrobotics.junction.GenerateBlank";
  private static final AnnotationSpec GENERATED_ANNOTATION =
      AnnotationSpec.builder(Generated.class)
          .addMember("value", "$S", GenerateBlankAnnotationProcessor.class.getCanonicalName())
          .build();

  @Override
  public boolean process(Set<? extends TypeElement> annotations, RoundEnvironment roundEnv) {
    TypeElement annotation =
        annotations.stream()
            .filter(te -> te.getQualifiedName().contentEquals(ANNOTATION_NAME))
            .findFirst()
            .orElse(null);
    if (annotation == null) {
      return false;
    }

    Elements elements = processingEnv.getElementUtils();
    Types types = processingEnv.getTypeUtils();

    for (Element element : roundEnv.getElementsAnnotatedWith(annotation)) {
      if (element.getKind() != ElementKind.INTERFACE
          && !(element.getKind() == ElementKind.CLASS
              && element.getModifiers().contains(Modifier.ABSTRACT))) {
        processingEnv
            .getMessager()
            .printMessage(
                Diagnostic.Kind.ERROR,
                "[AdvantageKit] @GenerateBlank can only be applied to interfaces or abstract classes",
                element);
        continue;
      }

      TypeElement targetElement = (TypeElement) element;
      if (hasPrivateEnclosingOrSelf(targetElement)) {
        processingEnv
            .getMessager()
            .printMessage(
                Diagnostic.Kind.ERROR,
                "[AdvantageKit] @GenerateBlank cannot be applied to a private interface or abstract class",
                targetElement);
        continue;
      }

      DeclaredType targetType = (DeclaredType) targetElement.asType();
      String blankPackage = elements.getPackageOf(targetElement).getQualifiedName().toString();
      String blankClassName = targetElement.getSimpleName() + "Blank";

      List<ExecutableElement> allMethods = new ArrayList<>();
      for (Element member : elements.getAllMembers(targetElement)) {
        if (member.getKind() == ElementKind.METHOD) {
          allMethods.add((ExecutableElement) member);
        }
      }

      List<ExecutableElement> methodsToImplement = new ArrayList<>();
      Set<String> seenSignatures = new HashSet<>();
      boolean hasError = false;

      for (ExecutableElement method : allMethods) {
        if (!method.getModifiers().contains(Modifier.ABSTRACT)) {
          continue;
        }
        if (isObjectMethod(method)) {
          continue;
        }
        if (isOverriddenByAnotherMember(method, allMethods, targetElement, elements)) {
          continue;
        }

        ExecutableType resolvedMethod = (ExecutableType) types.asMemberOf(targetType, method);
        String signatureKey = erasedSignatureKey(method, resolvedMethod, types);
        if (!seenSignatures.add(signatureKey)) {
          continue;
        }

        if (resolvedMethod.getReturnType().getKind() != TypeKind.VOID) {
          processingEnv
              .getMessager()
              .printMessage(
                  Diagnostic.Kind.ERROR,
                  "[AdvantageKit] Method \""
                      + method.getSimpleName()
                      + "\" in \""
                      + targetElement.getSimpleName()
                      + "\" must have a void return type",
                  method);
          hasError = true;
          continue;
        }

        methodsToImplement.add(method);
      }

      if (hasError) {
        continue;
      }

      TypeSpec.Builder classBuilder =
          TypeSpec.classBuilder(blankClassName)
              .addAnnotation(GENERATED_ANNOTATION)
              .addModifiers(Modifier.PUBLIC);
      if (targetElement.getKind() == ElementKind.INTERFACE) {
        classBuilder.addSuperinterface(TypeName.get(targetType));
      } else {
        // Is abstract class
        classBuilder.superclass(TypeName.get(targetType));
      }

      for (TypeParameterElement typeParam : targetElement.getTypeParameters()) {
        classBuilder.addTypeVariable(TypeVariableName.get(typeParam));
      }

      for (ExecutableElement method : methodsToImplement) {
        classBuilder.addMethod(MethodSpec.overriding(method, targetType, types).build());
      }

      JavaFile file = JavaFile.builder(blankPackage, classBuilder.build()).build();
      try {
        file.writeTo(processingEnv.getFiler());
      } catch (IOException e) {
        processingEnv
            .getMessager()
            .printMessage(
                Diagnostic.Kind.ERROR,
                "[AdvantageKit] Failed to write class \"" + blankClassName + "\": " + e,
                targetElement);
      }
    }

    return true;
  }

  private static boolean hasPrivateEnclosingOrSelf(Element element) {
    Element current = element;
    while (current != null && current.getKind() != ElementKind.PACKAGE) {
      if (current.getModifiers().contains(Modifier.PRIVATE)) {
        return true;
      }
      current = current.getEnclosingElement();
    }
    return false;
  }

  private static boolean isOverriddenByAnotherMember(
      ExecutableElement candidate,
      List<ExecutableElement> allMethods,
      TypeElement targetElement,
      Elements elements) {
    for (ExecutableElement other : allMethods) {
      if (other != candidate && elements.overrides(other, candidate, targetElement)) {
        return true;
      }
    }
    return false;
  }

  private static boolean isObjectMethod(ExecutableElement method) {
    String name = method.getSimpleName().toString();
    int paramCount = method.getParameters().size();
    if (paramCount == 0 && (name.equals("toString") || name.equals("hashCode"))) {
      return true;
    }
    if (paramCount == 1 && name.equals("equals")) {
      TypeMirror paramType = method.getParameters().get(0).asType();
      return paramType.toString().equals("java.lang.Object");
    }
    return false;
  }

  private static String erasedSignatureKey(
      ExecutableElement method, ExecutableType resolvedMethod, Types types) {
    StringBuilder key = new StringBuilder();
    key.append(method.getSimpleName()).append('(');
    List<? extends TypeMirror> paramTypes = resolvedMethod.getParameterTypes();
    for (int i = 0; i < paramTypes.size(); i++) {
      if (i > 0) {
        key.append(',');
      }
      key.append(types.erasure(paramTypes.get(i)));
    }
    key.append(')');
    return key.toString();
  }

  @Override
  public SourceVersion getSupportedSourceVersion() {
    return SourceVersion.latestSupported();
  }

  @Override
  public Set<String> getSupportedAnnotationTypes() {
    return Set.of(ANNOTATION_NAME);
  }
}
