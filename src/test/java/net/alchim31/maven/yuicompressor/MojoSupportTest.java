/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * See LICENSE file for details.
 *
 * Copyright 2012-2026 Hazendaz.
 */
package net.alchim31.maven.yuicompressor;

import java.io.File;
import java.nio.file.Files;
import java.util.List;

import org.apache.maven.model.Resource;
import org.apache.maven.plugin.LegacySupport;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugin.MojoFailureException;
import org.codehaus.plexus.build.DefaultBuildContext;
import org.codehaus.plexus.build.connect.BuildConnection;
import org.codehaus.plexus.build.messages.MessageBuilder;
import org.codehaus.plexus.build.messages.Messages;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mockito;
import org.sonatype.plexus.build.incremental.BuildContext;

/**
 * The Class MojoSupportTest.
 */
class MojoSupportTest {

    /** The dir. */
    @TempDir
    File dir;

    /**
     * Instantiates a new mojo support test.
     */
    MojoSupportTest() {
    }

    /**
     * Execute skips all work when configured to skip.
     *
     * @throws Exception
     *             the exception
     */
    @Test
    void executeSkipsAllWorkWhenConfiguredToSkip() throws Exception {
        TestMojo mojo = configuredMojo();
        set(mojo, "skip", true);
        mojo.execute();
        Assertions.assertEquals(0, mojo.processed);
    }

    /**
     * Execute processes source resources and webapp.
     *
     * @throws Exception
     *             the exception
     */
    @Test
    void executeProcessesSourceResourcesAndWebapp() throws Exception {
        File source = directory("source", "a.js");
        File resource = directory("resource", "b.js");
        File webapp = directory("webapp", "c.js");
        Resource r = new Resource();
        r.setDirectory(resource.getPath());
        r.setTargetPath("assets");
        TestMojo mojo = configuredMojo();
        set(mojo, "sourceDirectory", source);
        set(mojo, "outputDirectory", dir.toPath().resolve("classes").toFile());
        set(mojo, "resources", List.of(r));
        set(mojo, "warSourceDirectory", webapp);
        set(mojo, "webappDirectory", dir.toPath().resolve("webapp-out").toFile());
        set(mojo, "excludeWarSourceDirectory", false);
        mojo.execute();
        Assertions.assertEquals(3, mojo.processed);
    }

    /**
     * Execute fails on warnings when requested.
     *
     * @throws Exception
     *             the exception
     */
    @Test
    void executeFailsOnWarningsWhenRequested() throws Exception {
        TestMojo mojo = configuredMojo();
        set(mojo, "failOnWarning", true);
        set(mojo, "sourceDirectory", directory("warning-source", "a.js"));
        mojo.warning = true;
        Assertions.assertThrows(MojoFailureException.class, mojo::execute);
        Assertions.assertTrue(mojo.jswarn);
    }

    /**
     * Execute wraps processing exceptions.
     *
     * @throws Exception
     *             the exception
     */
    @Test
    void executeWrapsProcessingExceptions() throws Exception {
        TestMojo mojo = configuredMojo();
        mojo.fail = true;
        Assertions.assertThrows(MojoExecutionException.class, mojo::execute);
    }

    /**
     * Execute reports existing directory with no matching files.
     *
     * @throws Exception
     *             the exception
     */
    @Test
    void executeReportsExistingDirectoryWithNoMatchingFiles() throws Exception {
        TestMojo mojo = configuredMojo();
        File source = dir.toPath().resolve("empty-source").toFile();
        Files.createDirectories(source.toPath());
        set(mojo, "sourceDirectory", source);

        Assertions.assertDoesNotThrow(mojo::execute);
        Assertions.assertEquals(0, mojo.processed);
    }

    /**
     * Execute wraps failure when destination is null.
     *
     * @throws Exception
     *             the exception
     */
    @Test
    void executeWrapsFailureWhenDestinationIsNull() throws Exception {
        TestMojo mojo = configuredMojo();
        File source = directory("null-destination", "a.js");
        set(mojo, "sourceDirectory", source);
        set(mojo, "outputDirectory", null);

        MojoExecutionException error = Assertions.assertThrows(MojoExecutionException.class, mojo::execute);
        Assertions.assertInstanceOf(MojoFailureException.class, error.getCause());
    }

    /**
     * Directory.
     *
     * @param name
     *            the name
     * @param fileName
     *            the file name
     *
     * @return the file
     *
     * @throws Exception
     *             the exception
     */
    private File directory(String name, String fileName) throws Exception {
        File result = dir.toPath().resolve(name).toFile();
        Files.createDirectories(result.toPath());
        Files.writeString(result.toPath().resolve(fileName), "content");
        return result;
    }

    /**
     * Configured mojo.
     *
     * @return the test mojo
     *
     * @throws Exception
     *             the exception
     */
    private TestMojo configuredMojo() throws Exception {
        TestMojo mojo = new TestMojo();
        BuildContext legacyContext = Mockito.mock(BuildContext.class);
        Mockito.when(legacyContext.isIncremental()).thenReturn(false);
        set(mojo, "buildContext", new DefaultBuildContext(legacyContext, Mockito.mock(BuildConnection.class),
                Mockito.mock(LegacySupport.class)));
        Messages messages = Mockito.mock(Messages.class);
        MessageBuilder builder = Mockito.mock(MessageBuilder.class);
        Mockito.when(messages.warning(Mockito.any(java.nio.file.Path.class))).thenReturn(builder);
        Mockito.when(builder.line(Mockito.anyInt())).thenReturn(builder);
        Mockito.when(builder.column(Mockito.anyInt())).thenReturn(builder);
        set(mojo, "messages", messages);
        set(mojo, "sourceDirectory", dir.toPath().resolve("absent-source").toFile());
        set(mojo, "outputDirectory", dir.toPath().resolve("classes").toFile());
        set(mojo, "resources", List.of());
        set(mojo, "excludeResources", false);
        set(mojo, "excludeWarSourceDirectory", true);
        return mojo;
    }

    /**
     * Set.
     *
     * @param target
     *            the target
     * @param name
     *            the name
     * @param value
     *            the value
     *
     * @throws Exception
     *             the exception
     */
    private static void set(Object target, String name, Object value) throws Exception {
        Class<?> type = target.getClass();
        while (type != null) {
            try {
                var field = type.getDeclaredField(name);
                field.setAccessible(true);
                field.set(target, value);
                return;
            } catch (NoSuchFieldException e) {
                type = type.getSuperclass();
            }
        }
        throw new NoSuchFieldException(name);
    }

    /**
     * The Class TestMojo.
     */
    private static class TestMojo extends MojoSupport {
        /** The processed. */
        private int processed;
        /** The warning. */
        private boolean warning;
        /** The fail. */
        private boolean fail;

        /**
         * Instantiates a new test mojo.
         */
        private TestMojo() {
        }

        @Override
        protected String[] getDefaultIncludes() {
            return new String[] { "**/*.js" };
        }

        @Override
        protected void beforeProcess() throws java.io.IOException {
            if (fail) {
                throw new java.io.IOException("expected failure");
            }
        }

        @Override
        protected void afterProcess() {
        }

        @Override
        protected void processFile(SourceFile src) {
            processed++;
            if (warning) {
                jsErrorReporter.warning("test warning", null, 1, "a.js", 1);
            }
        }
    }
}
