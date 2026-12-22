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

class MojoSupportTest {

    @TempDir
    File dir;

    @Test
    void executeSkipsAllWorkWhenConfiguredToSkip() throws Exception {
        TestMojo mojo = configuredMojo();
        set(mojo, "skip", true);
        mojo.execute();
        Assertions.assertEquals(0, mojo.processed);
    }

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

    @Test
    void executeFailsOnWarningsWhenRequested() throws Exception {
        TestMojo mojo = configuredMojo();
        set(mojo, "failOnWarning", true);
        set(mojo, "sourceDirectory", directory("warning-source", "a.js"));
        mojo.warning = true;
        Assertions.assertThrows(MojoFailureException.class, mojo::execute);
        Assertions.assertTrue(mojo.jswarn);
    }

    @Test
    void executeWrapsProcessingExceptions() throws Exception {
        TestMojo mojo = configuredMojo();
        mojo.fail = true;
        Assertions.assertThrows(MojoExecutionException.class, mojo::execute);
    }

    private File directory(String name, String fileName) throws Exception {
        File result = dir.toPath().resolve(name).toFile();
        Files.createDirectories(result.toPath());
        Files.writeString(result.toPath().resolve(fileName), "content");
        return result;
    }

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

    private static class TestMojo extends MojoSupport {
        private int processed;
        private boolean warning;
        private boolean fail;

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
