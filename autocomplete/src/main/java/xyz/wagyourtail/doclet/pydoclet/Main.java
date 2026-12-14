// SPDX-License-Identifier: MPL-2.0
package xyz.wagyourtail.doclet.pydoclet;

import com.sun.source.util.DocTrees;
import jdk.javadoc.doclet.Doclet;
import jdk.javadoc.doclet.DocletEnvironment;
import jdk.javadoc.doclet.Reporter;
import xyz.wagyourtail.FileHandler;
import xyz.wagyourtail.doclet.options.IgnoredItem;
import xyz.wagyourtail.doclet.options.OutputDirectory;
import xyz.wagyourtail.doclet.options.Version;
import xyz.wagyourtail.doclet.pydoclet.parsers.ClassParser;

import javax.lang.model.SourceVersion;
import javax.lang.model.element.*;
import javax.lang.model.util.Elements;
import javax.lang.model.util.Types;
import javax.tools.Diagnostic;
import java.io.File;
import java.util.*;

public class Main implements Doclet {
    public static Reporter reporter;
    public static DocTrees treeUtils;
    public static Elements elementUtils;
    public static Types typeUtils;
    public static Map<Element, ClassParser> internalClasses;

    @Override
    public void init(Locale locale, Reporter reporter) {
        Main.reporter = reporter;
    }

    @Override
    public String getName() {
        return "Python generator";
    }

    @Override
    public Set<? extends Option> getSupportedOptions() {
        return Set.of(new Version(), new OutputDirectory(), new IgnoredItem("-doctitle", 1),
                new IgnoredItem("-notimestamp", 0), new IgnoredItem("-windowtitle", 1));
    }

    @Override
    public SourceVersion getSupportedSourceVersion() {
        return SourceVersion.latestSupported();
    }

    @Override
    public boolean run(DocletEnvironment environment) {
        typeUtils = environment.getTypeUtils();
        treeUtils = environment.getDocTrees();
        elementUtils = environment.getElementUtils();
        internalClasses = new LinkedHashMap<>();
        Map<String, Map<String, String>> classes = new TreeMap<>();
        File outDir = OutputDirectory.outputDir;
        try {
            if (!outDir.exists() && !outDir.mkdirs()) {
                throw new IllegalStateException("Failed to create Python output directory");
            }
            environment.getIncludedElements().stream().filter(e -> e instanceof TypeElement)
                    .map(e -> (TypeElement) e).sorted(Comparator.comparing(e -> e.getQualifiedName().toString()))
                    .forEach(e -> {
                        internalClasses.put(e, new ClassParser(e));
                        String name = ClassParser.getClassName(e);
                        String module = "rest";
                        String alias = name;
                        AnnotationMirror library = annotation(e, "Library");
                        if (library != null) {
                            module = "libraries";
                            alias = String.valueOf(getAnnotationValue("value", library));
                        } else if (annotation(e, "Event") != null) {
                            module = "events";
                        } else if (name.contains("Helper")) {
                            module = "helpers";
                        } else if (name.contains("Mixin")) {
                            module = "mixins";
                        }
                        classes.computeIfAbsent(module, key -> new TreeMap<>()).put(name, alias);
                    });
            for (Map.Entry<String, Map<String, String>> entry : classes.entrySet()) {
                StringBuilder sb = new StringBuilder("from typing import TypeVar\n\n");
                sb.append("from .EventContainer import EventContainer\nfrom .BaseEvent import BaseEvent\n");
                for (String name : entry.getValue().keySet()) {
                    sb.append("from .").append(name).append(" import ").append(name).append("\n");
                }
                sb.append("\nFile = TypeVar(\"java.io.File\")\n\n");
                if (entry.getKey().equals("libraries")) {
                    for (Map.Entry<String, String> alias : entry.getValue().entrySet()) {
                        sb.append(alias.getValue()).append(" = ").append(alias.getKey()).append("()\n");
                    }
                    sb.append("context = EventContainer()\nfile = File()\nevent = BaseEvent()\n");
                }
                new FileHandler(new File(outDir, entry.getKey() + ".py")).write(sb.toString());
            }
            for (ClassParser parser : internalClasses.values()) {
                new FileHandler(new File(outDir, ClassParser.getClassName(parser.type) + ".py")).write(parser.parseClass());
            }
            StringBuilder sb = new StringBuilder();
            for (String module : classes.keySet()) {
                if (!module.equals("libraries")) {
                    sb.append("from .").append(module).append(" import *\n");
                }
            }
            if (classes.containsKey("libraries")) {
                sb.append("from .libraries import *\n");
            }
            new FileHandler(new File(outDir, "__init__.py")).write(sb.toString());
        } catch (Exception e) {
            reporter.print(Diagnostic.Kind.ERROR, e.toString());
            return false;
        }
        return true;
    }

    private static AnnotationMirror annotation(TypeElement type, String name) {
        return type.getAnnotationMirrors().stream()
                .filter(a -> a.getAnnotationType().asElement().getSimpleName().contentEquals(name))
                .findFirst().orElse(null);
    }

    public static Object getAnnotationValue(String key, AnnotationMirror annotation) {
        for (Map.Entry<? extends ExecutableElement, ? extends AnnotationValue> el : annotation.getElementValues().entrySet()) {
            if (el.getKey().getSimpleName().contentEquals(key)) {
                return el.getValue().getValue();
            }
        }
        return null;
    }
}
