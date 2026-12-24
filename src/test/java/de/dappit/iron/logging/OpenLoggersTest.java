// SPDX-License-Identifier: Apache-2.0
// Copyright (c) Dapp-IT Solutions GmbH in der Gründung

package de.dappit.iron.logging;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.CodeElement;
import java.lang.classfile.MethodModel;
import java.lang.classfile.instruction.ConstantInstruction;
import java.lang.classfile.instruction.InvokeDynamicInstruction;
import java.lang.classfile.instruction.InvokeInstruction;
import java.lang.constant.ClassDesc;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.stream.Collectors;
import org.assertj.core.presentation.StandardRepresentation;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The list of the floor does not go stale unseen. This test reads the jars of the clients on its class path: every class in them that logs below INFO, and every
 * name a logger is asked for by, is under {@link WireLoggerFloor#FLOORED} or in {@link OpenLoggers}, where its texts have been read. A new version that logs
 * under a new name turns it red, and the failure shows that name with its texts. What it does not see is a new text of a name already read;
 * {@link WhatCrossesTheWireTest} sees that one if one of its calls prints it.
 */
class OpenLoggersTest {

    private static final Set<String> BELOW_INFO = Set.of("trace", "debug", "traceDebug", "fine", "finer", "finest", "config");
    private static final String ANY_LEVEL = "java/util/logging/Logger|java/lang/System[$]Logger|.*/netty/util/internal/logging/InternalLogger";
    private static final Set<String> FACTORY = Set.of("getLogger", "getLog", "forLogName", "getInstance");
    private static final List<String> SHADED = List.of("org.apache.pulsar.shade.org.asynchttpclient.", "org.apache.pulsar.shade.io.netty.handler.");

    /** Names no jar here shows: the two that Spring joins from pieces when it runs, one of the JDK's, and one of a client this class path has only under another package. */
    private static final List<String> NOT_IN_A_JAR = List.of("org.springframework.web.HttpLogging", "org.springframework.web.SimpLogging", "sun.net.www.protocol.http.HttpURLConnection",
            "org.asynchttpclient.netty.handler");

    @Test
    void everyNameTheClientsLogUnderBelowInfoIsFlooredOrHasBeenRead() throws IOException {
        Set<String> named = new TreeSet<>();
        Map<String, Set<String>> found = clients(named);
        assertThat(WireLoggerFloor.FLOORED).filteredOn(name -> named.stream().noneMatch(one -> one.equals(name) || one.startsWith(name + ".")))
                .as("on the floor's list, and no client here has a class or a logger of that name any more").isEqualTo(NOT_IN_A_JAR);
        Map<String, Set<String>> unread = new TreeMap<>(found);
        unread.keySet().removeIf(name -> WireLoggerFloor.floored(name) || OpenLoggers.READ.contains(name));
        assertThat(unread).withRepresentation(new LineByLine()).as("new here: read the texts, then put the name on the floor's list with a call that proves it, or in OpenLoggers").isEmpty();
    }

    /** The reader itself: it finds a logger that takes its class's name and one that is asked for by a name, each with its text. */
    @Test
    void aNewNameIsSeenWithItsText() throws IOException {
        Map<String, Set<String>> found = new TreeMap<>();
        try (InputStream planted = Planted.class.getResourceAsStream("OpenLoggersTest$Planted.class")) {
            read(planted.readAllBytes(), found, new TreeSet<>());
        }
        assertThat(found).containsOnlyKeys(OpenLoggersTest.class.getName(), "com.example.client.wire");
        assertThat(found.get(OpenLoggersTest.class.getName())).anyMatch(text -> text.contains("the body is"));
        assertThat(found.get("com.example.client.wire")).anyMatch(text -> text.contains("the body is"));
        assertThat(found.keySet()).noneMatch(WireLoggerFloor::floored).noneMatch(OpenLoggers.READ::contains);
    }

    /** One name a line, with its texts: a diff to read, however long. */
    private static final class LineByLine extends StandardRepresentation {
        @Override
        public String toStringOf(Object value) {
            return value instanceof Map<?, ?> map ? map.entrySet().stream().map(one -> "\n" + one.getKey() + "  " + one.getValue()).collect(Collectors.joining()) : super.toStringOf(value);
        }
    }

    static final class Planted {
        private static final Logger OWN = LoggerFactory.getLogger(Planted.class);
        private static final Logger NAMED = LoggerFactory.getLogger("com.example.client.wire");

        void send(String body) {
            OWN.trace("the body is {}", body);
            NAMED.debug("the body is " + body);
        }
    }

    /**
     * Each name the clients log under below INFO, with the texts beside it: of every jar on the class path that holds a name of the floor. {@code named} takes
     * these names too, and every class the clients' code names: a class may hold the logger that the classes under it log with.
     */
    private static Map<String, Set<String>> clients(Set<String> named) throws IOException {
        Map<String, Set<String>> all = new TreeMap<>();
        for (String entry : System.getProperty("java.class.path").split(File.pathSeparator)) {
            if (!entry.endsWith(".jar")) {
                continue;
            }
            Map<String, Set<String>> names = new TreeMap<>();
            Set<String> here = new TreeSet<>();
            try (JarFile jar = new JarFile(entry)) {
                for (JarEntry one : Collections.list(jar.entries())) {
                    String name = one.getName().replace('/', '.');
                    if (name.endsWith(".class") && !name.startsWith("META-INF.") && (!name.contains(".shade.") || SHADED.stream().anyMatch(name::startsWith))) {
                        try (InputStream bytes = jar.getInputStream(one)) {
                            read(bytes.readAllBytes(), names, here);
                        }
                    }
                }
            }
            if (names.keySet().stream().anyMatch(WireLoggerFloor::floored)) {
                all.putAll(names);
                named.addAll(here);
            }
        }
        return all;
    }

    private static void read(byte[] bytes, Map<String, Set<String>> found, Set<String> named) {
        ClassModel type = ClassFile.of().parse(bytes);
        Set<String> names = new TreeSet<>();
        Set<String> texts = new TreeSet<>();
        for (MethodModel method : type.methods()) {
            List<String> said = new ArrayList<>();
            boolean logs = false;
            String last = null;
            for (CodeElement one : method.code().map(code -> code.elementList()).orElse(List.of())) {
                if (one instanceof InvokeInstruction call) {
                    String owner = call.owner().asInternalName();
                    String name = call.name().stringValue();
                    logs |= BELOW_INFO.contains(name) && owner.matches(".*(Log|Logger|LogAccessor|LogFormatUtils)") || name.equals("log") && owner.matches(ANY_LEVEL);
                    if (FACTORY.contains(name) && owner.matches(".*(Log|Logger|Logging)[A-Za-z]*") && last != null && last.matches("[\\w$]+([.][\\w$]+)*")) {
                        names.add(last);
                    }
                }
                last = null;
                if (one instanceof ConstantInstruction constant && constant.constantValue() instanceof String text) {
                    said.add(last = text);
                } else if (one instanceof ConstantInstruction constant && constant.constantValue() instanceof ClassDesc other && other.isClassOrInterface()) {
                    named.add(other.descriptorString().substring(1).replace(";", "").replace('/', '.'));
                } else if (one instanceof InvokeDynamicInstruction joined) {
                    joined.bootstrapArgs().stream().filter(String.class::isInstance).forEach(text -> said.add(text.toString().replace('\1', '_')));
                }
            }
            if (logs) {
                names.add(type.thisClass().asInternalName().replace('/', '.').replaceFirst("[$].*", ""));   // a class inside another logs with the outer one's logger
                texts.addAll(said);
            } else if (method.methodName().stringValue().startsWith("lambda$")) {
                texts.addAll(said);
            }
        }
        named.addAll(names);
        names.forEach(name -> found.computeIfAbsent(name, any -> new TreeSet<>()).addAll(texts));
    }
}
