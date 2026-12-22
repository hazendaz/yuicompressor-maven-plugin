/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * See LICENSE file for details.
 *
 * Copyright 2012-2026 Hazendaz.
 */
package net.alchim31.maven.yuicompressor;

import com.yahoo.platform.yui.compressor.CssCompressor;

import java.io.File;
import java.io.Writer;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.apache.maven.api.plugin.testing.InjectMojo;
import org.apache.maven.api.plugin.testing.MojoExtension;
import org.apache.maven.api.plugin.testing.MojoTest;
import org.apache.maven.model.Resource;
import org.apache.maven.plugin.LegacySupport;
import org.codehaus.plexus.build.DefaultBuildContext;
import org.codehaus.plexus.build.connect.BuildConnection;
import org.codehaus.plexus.build.messages.MessageBuilder;
import org.codehaus.plexus.build.messages.Messages;
import org.codehaus.plexus.util.Scanner;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentMatchers;
import org.mockito.Mockito;
import org.sonatype.plexus.build.incremental.BuildContext;

/**
 * Tests for {@link YuiCompressorMojo} using the maven-plugin-testing-harness 3.5.1 JUnit 5 extension
 * ({@code @MojoTest}) combined with direct instantiation tests.
 */
@MojoTest
class YuiCompressorMojoTest {

    /** Temporary directory for test output files. */
    @TempDir
    File tempDir;

    /**
     * Instantiates a new yui compressor mojo test.
     */
    YuiCompressorMojoTest() {
    }

    // ---------------------------------------------------------------- harness-based tests

    /**
     * Verify that the mojo can be looked up via the harness and has the expected configuration values from the test
     * pom.
     *
     * @param mojo
     *            the mojo instance injected by {@link MojoExtension}
     *
     * @throws Exception
     *             if field access fails
     */
    @Test
    @InjectMojo(goal = "compress", pom = "src/test/resources/unit/compress-basic-test/pom.xml")
    void testMojoConfiguredByHarness_hasExpectedConfigValues(YuiCompressorMojo mojo) throws Exception {
        Assertions.assertNotNull(mojo, "Mojo must be injected by the harness");
        // Encoding set to UTF-8 in the test pom
        final String encoding = (String) MojoExtension.getVariableValueFromObject(mojo, "encoding");
        Assertions.assertEquals("UTF-8", encoding, "encoding should be UTF-8 from test pom");
        // statistics disabled in the test pom
        final boolean statistics = (boolean) MojoExtension.getVariableValueFromObject(mojo, "statistics");
        Assertions.assertFalse(statistics, "statistics should be false per test pom");
        // default suffix should be the default "-min"
        final String suffix = (String) MojoExtension.getVariableValueFromObject(mojo, "suffix");
        Assertions.assertEquals("-min", suffix, "suffix should be '-min' (default)");
    }

    /**
     * Execute an injected mojo against a temporary project tree so descriptor injection, Maven services, and the
     * compressor work together through the plugin testing harness.
     *
     * @param mojo
     *            the mojo instance injected by {@link MojoExtension}
     *
     * @throws Exception
     *             if test setup or execution fails
     */
    @Test
    @InjectMojo(goal = "compress", pom = "src/test/resources/unit/compress-basic-test/pom.xml")
    void testMojoInjectedByHarness_executesConfiguredProject(YuiCompressorMojo mojo) throws Exception {
        File source = tempDir.toPath().resolve("harness-source").toFile();
        Files.createDirectories(source.toPath());
        Files.writeString(source.toPath().resolve("harness.js"), "function harnessFunction(value) { return value; }");
        File output = tempDir.toPath().resolve("harness-output").toFile();

        MojoExtension.setVariableValueToObject(mojo, "sourceDirectory", source);
        MojoExtension.setVariableValueToObject(mojo, "outputDirectory", output);
        MojoExtension.setVariableValueToObject(mojo, "excludeResources", true);
        MojoExtension.setVariableValueToObject(mojo, "excludeWarSourceDirectory", true);

        mojo.execute();

        Assertions.assertTrue(output.toPath().resolve("harness-min.js").toFile().isFile(),
                "Harness injected mojo should compress the configured source file");
    }

    // ---------------------------------------------------------------- ratioOfSize

    /**
     * Test ratioOfSize with two files of known sizes.
     *
     * @throws Exception
     *             if test setup fails
     */
    @Test
    void testRatioOfSize_regularFiles() throws Exception {
        final var mojo = new YuiCompressorMojo();
        final File large = tempDir.toPath().resolve("large.js").toFile();
        final File small = tempDir.toPath().resolve("small.js").toFile();
        Files.write(large.toPath(), new byte[100]);
        Files.write(small.toPath(), new byte[50]);

        final long ratio = mojo.ratioOfSize(large, small);
        Assertions.assertEquals(50L, ratio, "Expected 50% ratio");
    }

    /**
     * Test ratioOfSize when the "100%" file is empty – Math.max prevents division by zero.
     *
     * @throws Exception
     *             if test setup fails
     */
    @Test
    void testRatioOfSize_emptyBaseFile() throws Exception {
        final var mojo = new YuiCompressorMojo();
        final File empty = tempDir.toPath().resolve("empty.js").toFile();
        final File small = tempDir.toPath().resolve("small.js").toFile();
        Files.write(empty.toPath(), new byte[0]);
        Files.write(small.toPath(), new byte[1]);

        // Math.max(0, 1) → base = 1; ratio = 1*100/1 = 100
        final long ratio = mojo.ratioOfSize(empty, small);
        Assertions.assertEquals(100L, ratio);
    }

    /**
     * Test ratioOfSize when both files are the same size.
     *
     * @throws Exception
     *             if test setup fails
     */
    @Test
    void testRatioOfSize_sameSize() throws Exception {
        final var mojo = new YuiCompressorMojo();
        final File f1 = tempDir.toPath().resolve("f1.js").toFile();
        final File f2 = tempDir.toPath().resolve("f2.js").toFile();
        Files.write(f1.toPath(), new byte[200]);
        Files.write(f2.toPath(), new byte[200]);

        Assertions.assertEquals(100L, mojo.ratioOfSize(f1, f2));
    }

    // ----------------------------------------------------------- gzipIfRequested

    /**
     * Test that gzipIfRequested returns null when gzip is disabled.
     *
     * @throws Exception
     *             if test setup fails
     */
    @Test
    void testGzipIfRequested_gzipDisabled_returnsNull() throws Exception {
        final var mojo = createMojoWithBuildContext();
        MojoExtension.setVariableValueToObject(mojo, "gzip", false);

        final File file = tempDir.toPath().resolve("test.js").toFile();
        Files.write(file.toPath(), "var x=1;".getBytes(StandardCharsets.UTF_8));

        Assertions.assertNull(mojo.gzipIfRequested(file), "Expected null when gzip is disabled");
    }

    /**
     * Test that gzipIfRequested returns null when the provided file is null.
     *
     * @throws Exception
     *             if test setup fails
     */
    @Test
    void testGzipIfRequested_nullFile_returnsNull() throws Exception {
        final var mojo = createMojoWithBuildContext();
        MojoExtension.setVariableValueToObject(mojo, "gzip", true);
        MojoExtension.setVariableValueToObject(mojo, "level", 9);

        Assertions.assertNull(mojo.gzipIfRequested(null), "Expected null for null file");
    }

    /**
     * Test that gzipIfRequested returns null when the file does not exist.
     *
     * @throws Exception
     *             if test setup fails
     */
    @Test
    void testGzipIfRequested_fileNotExists_returnsNull() throws Exception {
        final var mojo = createMojoWithBuildContext();
        MojoExtension.setVariableValueToObject(mojo, "gzip", true);
        MojoExtension.setVariableValueToObject(mojo, "level", 9);

        final File missing = tempDir.toPath().resolve("nonexistent.js").toFile();
        Assertions.assertNull(mojo.gzipIfRequested(missing), "Expected null when file does not exist");
    }

    /**
     * Test that gzipIfRequested returns null when the file is already a .gz file.
     *
     * @throws Exception
     *             if test setup fails
     */
    @Test
    void testGzipIfRequested_alreadyGzipped_returnsNull() throws Exception {
        final var mojo = createMojoWithBuildContext();
        MojoExtension.setVariableValueToObject(mojo, "gzip", true);
        MojoExtension.setVariableValueToObject(mojo, "level", 9);

        final File gzFile = tempDir.toPath().resolve("test.js.gz").toFile();
        Files.write(gzFile.toPath(), new byte[] { 0x1f, (byte) 0x8b });

        Assertions.assertNull(mojo.gzipIfRequested(gzFile), "Expected null for already-gzipped file");
    }

    /**
     * Test that gzipIfRequested creates a .gz file when gzip is enabled and the source file exists.
     *
     * @throws Exception
     *             if test setup fails
     */
    @Test
    void testGzipIfRequested_validFile_createsGzFile() throws Exception {
        final var mojo = createMojoWithBuildContext();
        MojoExtension.setVariableValueToObject(mojo, "gzip", true);
        MojoExtension.setVariableValueToObject(mojo, "level", 9);

        final File jsFile = tempDir.toPath().resolve("test.js").toFile();
        Files.write(jsFile.toPath(), "function hello(){}".getBytes(StandardCharsets.UTF_8));

        final File gzFile = mojo.gzipIfRequested(jsFile);

        Assertions.assertNotNull(gzFile, "Expected a gzipped file to be created");
        Assertions.assertTrue(gzFile.exists(), "Gzipped file should exist on disk");
        Assertions.assertTrue(gzFile.getName().endsWith(".gz"), "Gzipped file should have .gz extension");
        Assertions.assertTrue(gzFile.length() > 0, "Gzipped file should not be empty");
    }

    // ------------------------------------------------------ mojo execute via direct instantiation

    /**
     * Test that mojo execution is skipped when the {@code skip} parameter is true.
     *
     * @throws Exception
     *             if setup or execution fails
     */
    @Test
    void testMojoExecute_skipTrue_doesNotProcess() throws Exception {
        final var mojo = createAndConfigureMojo(tempDir.toPath().resolve("webapp-skip").toFile(),
                tempDir.toPath().resolve("output-skip").toFile());
        MojoExtension.setVariableValueToObject(mojo, "skip", true);

        // Should complete without any processing (and without NullPointerException)
        mojo.execute();
    }

    /**
     * Test that JS files are compressed when the mojo processes a webapp directory containing a JS file.
     *
     * @throws Exception
     *             if test fails
     */
    @Test
    void testMojoExecute_compressesJsFile() throws Exception {
        final File webappDir = tempDir.toPath().resolve("webapp").toFile();
        webappDir.mkdirs();
        final File jsFile = webappDir.toPath().resolve("app.js").toFile();
        Files.write(jsFile.toPath(),
                "function greet(name) { var msg = 'Hello ' + name; return msg; }".getBytes(StandardCharsets.UTF_8));

        final File outputDir = tempDir.toPath().resolve("output").toFile();
        outputDir.mkdirs();

        final var mojo = createAndConfigureMojo(webappDir, outputDir);
        mojo.execute();

        final File compressedJs = outputDir.toPath().resolve("app-min.js").toFile();
        Assertions.assertTrue(compressedJs.exists(), "Compressed JS file should be created");
        Assertions.assertTrue(compressedJs.length() < jsFile.length(),
                "Compressed file should be smaller than original");
    }

    /**
     * Test that CSS files are compressed when the mojo processes a webapp directory containing a CSS file.
     *
     * @throws Exception
     *             if test fails
     */
    @Test
    void testMojoExecute_compressesCssFile() throws Exception {
        final File webappDir = tempDir.toPath().resolve("webapp-css").toFile();
        webappDir.mkdirs();
        final File cssFile = webappDir.toPath().resolve("style.css").toFile();
        Files.write(cssFile.toPath(), "body {\n  background-color: white;\n  color: black;\n  font-size: 14px;\n}\n"
                .getBytes(StandardCharsets.UTF_8));

        final File outputDir = tempDir.toPath().resolve("output-css").toFile();
        outputDir.mkdirs();

        final var mojo = createAndConfigureMojo(webappDir, outputDir);
        mojo.execute();

        final File compressedCss = outputDir.toPath().resolve("style-min.css").toFile();
        Assertions.assertTrue(compressedCss.exists(), "Compressed CSS file should be created");
        Assertions.assertTrue(compressedCss.length() < cssFile.length(),
                "Compressed CSS should be smaller than original");
    }

    /**
     * Test that the {@code nosuffix} option writes the compressed output with the original filename.
     *
     * @throws Exception
     *             if test fails
     */
    @Test
    void testMojoExecute_nosuffix_writesOriginalFilename() throws Exception {
        final File webappDir = tempDir.toPath().resolve("webapp-nosuffix").toFile();
        webappDir.mkdirs();
        final File jsFile = webappDir.toPath().resolve("app.js").toFile();
        Files.write(jsFile.toPath(), "function f(x) { return x * 2; }".getBytes(StandardCharsets.UTF_8));

        final File outputDir = tempDir.toPath().resolve("output-nosuffix").toFile();
        outputDir.mkdirs();

        final var mojo = createAndConfigureMojo(webappDir, outputDir);
        MojoExtension.setVariableValueToObject(mojo, "nosuffix", true);

        mojo.execute();

        final File outputFile = outputDir.toPath().resolve("app.js").toFile();
        Assertions.assertTrue(outputFile.exists(), "Output JS file with original name should be created");
    }

    /**
     * Test that already-minified files (matching the suffix pattern) are skipped.
     *
     * @throws Exception
     *             if test setup fails
     */
    @Test
    void testMojoExecute_alreadyMinifiedFile_isSkipped() throws Exception {
        final File webappDir = tempDir.toPath().resolve("webapp-skipmin").toFile();
        webappDir.mkdirs();
        final File minFile = webappDir.toPath().resolve("app-min.js").toFile();
        Files.write(minFile.toPath(), "function f(x){return x*2;}".getBytes(StandardCharsets.UTF_8));

        final File outputDir = tempDir.toPath().resolve("output-skipmin").toFile();
        outputDir.mkdirs();

        final var mojo = createAndConfigureMojo(webappDir, outputDir);
        mojo.execute();

        // app-min.js should not be re-processed (no app-min-min.js created)
        final File doubleMin = outputDir.toPath().resolve("app-min-min.js").toFile();
        Assertions.assertFalse(doubleMin.exists(), "Already-minified file should not be double-compressed");
    }

    /**
     * Test mojo execute already minified css file is skipped.
     *
     * @throws Exception
     *             the exception
     */
    @Test
    void testMojoExecute_alreadyMinifiedCssFile_isSkipped() throws Exception {
        File webapp = directoryWithFile("webapp-skipmin-css", "theme-min.css", "a{color:red}");
        File output = tempDir.toPath().resolve("output-skipmin-css").toFile();
        YuiCompressorMojo mojo = createAndConfigureMojo(webapp, output);

        mojo.execute();

        Assertions.assertFalse(output.toPath().resolve("theme-min-min.css").toFile().exists());
    }

    /**
     * Test mojo execute newer output is skipped unless forced.
     *
     * @throws Exception
     *             the exception
     */
    @Test
    void testMojoExecute_newerOutputIsSkippedUnlessForced() throws Exception {
        File webapp = directoryWithFile("webapp-newer", "app.js", "var original = true;");
        File output = tempDir.toPath().resolve("output-newer").toFile();
        Files.createDirectories(output.toPath());
        File existing = output.toPath().resolve("app-min.js").toFile();
        Files.writeString(existing.toPath(), "newer output");
        existing.setLastModified(System.currentTimeMillis() + 10_000);
        YuiCompressorMojo mojo = createAndConfigureMojo(webapp, output);

        mojo.execute();

        Assertions.assertEquals("newer output", Files.readString(existing.toPath(), StandardCharsets.UTF_8));
    }

    /**
     * Test that statistics logging does not throw an exception when files are processed.
     *
     * @throws Exception
     *             if test setup or execution fails
     */
    @Test
    void testMojoExecute_statisticsEnabled_doesNotThrow() throws Exception {
        final File webappDir = tempDir.toPath().resolve("webapp-stats").toFile();
        webappDir.mkdirs();
        final File jsFile = webappDir.toPath().resolve("app.js").toFile();
        Files.write(jsFile.toPath(), "var x = 1;".getBytes(StandardCharsets.UTF_8));

        final File outputDir = tempDir.toPath().resolve("output-stats").toFile();
        outputDir.mkdirs();

        final var mojo = createAndConfigureMojo(webappDir, outputDir);
        MojoExtension.setVariableValueToObject(mojo, "statistics", true);

        // Should not throw
        mojo.execute();
    }

    // ------------------------------------------------------- nocompress option

    /**
     * Test that the {@code nocompress} option copies the file as-is (no actual compression).
     *
     * @throws Exception
     *             if test setup or execution fails
     */
    @Test
    void testMojoExecute_nocompress_copiesFileAsIs() throws Exception {
        final File webappDir = tempDir.toPath().resolve("webapp-nocompress").toFile();
        webappDir.mkdirs();
        final String content = "function hello(name) { var msg = 'Hello ' + name; return msg; }";
        final File jsFile = webappDir.toPath().resolve("app.js").toFile();
        Files.write(jsFile.toPath(), content.getBytes(StandardCharsets.UTF_8));

        final File outputDir = tempDir.toPath().resolve("output-nocompress").toFile();
        outputDir.mkdirs();

        final var mojo = createAndConfigureMojo(webappDir, outputDir);
        MojoExtension.setVariableValueToObject(mojo, "nocompress", true);
        mojo.execute();

        final File outputFile = outputDir.toPath().resolve("app-min.js").toFile();
        Assertions.assertTrue(outputFile.exists(), "Output file should be created even with nocompress");
        final String outputContent = new String(Files.readAllBytes(outputFile.toPath()), StandardCharsets.UTF_8);
        Assertions.assertEquals(content, outputContent, "nocompress should copy file content unchanged");
    }

    // ------------------------------------------------------- gzip during processFile

    /**
     * Test that gzip=true creates a .gz file alongside the compressed output.
     *
     * @throws Exception
     *             if test setup or execution fails
     */
    @Test
    void testMojoExecute_gzipEnabled_createsGzFile() throws Exception {
        final File webappDir = tempDir.toPath().resolve("webapp-gzip-proc").toFile();
        webappDir.mkdirs();
        final File jsFile = webappDir.toPath().resolve("app.js").toFile();
        Files.write(jsFile.toPath(),
                "function greet(name) { var msg = 'Hello ' + name; return msg; }".getBytes(StandardCharsets.UTF_8));

        final File outputDir = tempDir.toPath().resolve("output-gzip-proc").toFile();
        outputDir.mkdirs();

        final var mojo = createAndConfigureMojo(webappDir, outputDir);
        MojoExtension.setVariableValueToObject(mojo, "gzip", true);
        MojoExtension.setVariableValueToObject(mojo, "level", 9);
        MojoExtension.setVariableValueToObject(mojo, "statistics", true);
        mojo.execute();

        final File gzFile = outputDir.toPath().resolve("app-min.js.gz").toFile();
        Assertions.assertTrue(gzFile.exists(), "A .gz file should be created when gzip=true");
        Assertions.assertTrue(gzFile.length() > 0, "The .gz file should not be empty");
    }

    // ------------------------------------------------------- statistics with CSS

    /**
     * Test that statistics logging works correctly for CSS files.
     *
     * @throws Exception
     *             if test setup or execution fails
     */
    @Test
    void testMojoExecute_statisticsEnabled_withCss() throws Exception {
        final File webappDir = tempDir.toPath().resolve("webapp-stats-css").toFile();
        webappDir.mkdirs();
        final File cssFile = webappDir.toPath().resolve("style.css").toFile();
        Files.write(cssFile.toPath(), "body {\n  background-color: white;\n  color: black;\n  font-size: 14px;\n}\n"
                .getBytes(StandardCharsets.UTF_8));

        final File outputDir = tempDir.toPath().resolve("output-stats-css").toFile();
        outputDir.mkdirs();

        final var mojo = createAndConfigureMojo(webappDir, outputDir);
        MojoExtension.setVariableValueToObject(mojo, "statistics", true);
        mojo.execute();

        final File compressedCss = outputDir.toPath().resolve("style-min.css").toFile();
        Assertions.assertTrue(compressedCss.exists(), "Compressed CSS should exist");
    }

    // ------------------------------------------------------- force option

    /**
     * Test that the {@code force} option re-compresses a file even when the output is newer than the input.
     *
     * @throws Exception
     *             if test setup or execution fails
     */
    @Test
    void testMojoExecute_forceOption_recompressesExistingOutput() throws Exception {
        final File webappDir = tempDir.toPath().resolve("webapp-force").toFile();
        webappDir.mkdirs();
        final File jsFile = webappDir.toPath().resolve("app.js").toFile();
        Files.write(jsFile.toPath(), "function f(x) { return x * 2; }".getBytes(StandardCharsets.UTF_8));

        final File outputDir = tempDir.toPath().resolve("output-force").toFile();
        outputDir.mkdirs();

        // First run without force
        final var mojo1 = createAndConfigureMojo(webappDir, outputDir);
        mojo1.execute();

        final File outputFile = outputDir.toPath().resolve("app-min.js").toFile();
        Assertions.assertTrue(outputFile.exists(), "Output should exist after first run");
        final long firstSize = outputFile.length();

        // Now run again with force=true; should re-compress
        final var mojo2 = createAndConfigureMojo(webappDir, outputDir);
        MojoExtension.setVariableValueToObject(mojo2, "force", true);
        mojo2.execute();

        Assertions.assertTrue(outputFile.exists(), "Output should still exist after forced re-compression");
        Assertions.assertEquals(firstSize, outputFile.length(), "Size should remain the same after re-compression");
    }

    // ------------------------------------------------------- useSmallestFile

    /**
     * Test that {@code useSmallestFile=true} keeps the original file when compressed output is larger.
     *
     * @throws Exception
     *             if test setup or execution fails
     */
    @Test
    void testMojoExecute_useSmallestFile_keepOriginalWhenCompressedIsLarger() throws Exception {
        final File webappDir = tempDir.toPath().resolve("webapp-smallest").toFile();
        webappDir.mkdirs();
        // Seed an older, larger output and force compression to cover the branch that preserves the input.
        final File jsFile = webappDir.toPath().resolve("tiny.js").toFile();
        Files.writeString(jsFile.toPath(), "1", StandardCharsets.UTF_8);

        final File outputDir = tempDir.toPath().resolve("output-smallest").toFile();
        outputDir.mkdirs();
        final File outputFile = outputDir.toPath().resolve("tiny-min.js").toFile();
        Files.writeString(outputFile.toPath(), "existing output that is larger than the input", StandardCharsets.UTF_8);

        final var mojo = createAndConfigureMojo(webappDir, outputDir);
        MojoExtension.setVariableValueToObject(mojo, "useSmallestFile", true);
        MojoExtension.setVariableValueToObject(mojo, "force", true);
        mojo.execute();

        Assertions.assertTrue(outputFile.exists(), "Output file should exist with useSmallestFile=true");
        Assertions.assertEquals("1", Files.readString(outputFile.toPath(), StandardCharsets.UTF_8),
                "The original should replace a larger existing output when useSmallestFile is enabled");
    }

    // ------------------------------------------------------- resources processing

    /**
     * Test that resource directories are processed when {@code excludeResources=false}.
     *
     * @throws Exception
     *             if test setup or execution fails
     */
    @Test
    void testMojoExecute_resourcesProcessed_whenNotExcluded() throws Exception {
        final File resourceDir = tempDir.toPath().resolve("resources").toFile();
        resourceDir.mkdirs();
        final File cssFile = resourceDir.toPath().resolve("theme.css").toFile();
        Files.write(cssFile.toPath(),
                "body {\n  background: white;\n  color: navy;\n}\n".getBytes(StandardCharsets.UTF_8));

        final File outputDir = tempDir.toPath().resolve("output-resources").toFile();
        outputDir.mkdirs();

        final var mojo = createAndConfigureMojo(tempDir.toPath().resolve("no-webapp").toFile(),
                tempDir.toPath().resolve("no-webapp-out").toFile());
        MojoExtension.setVariableValueToObject(mojo, "excludeWarSourceDirectory", true);
        MojoExtension.setVariableValueToObject(mojo, "excludeResources", false);
        MojoExtension.setVariableValueToObject(mojo, "outputDirectory", outputDir);

        // Set up a resource entry pointing to our resource directory
        final var resource = new Resource();
        resource.setDirectory(resourceDir.getAbsolutePath());
        MojoExtension.setVariableValueToObject(mojo, "resources", List.of(resource));

        mojo.execute();

        final File compressedCss = outputDir.toPath().resolve("theme-min.css").toFile();
        Assertions.assertTrue(compressedCss.exists(), "CSS from resource directory should be compressed");
    }

    // ------------------------------------------------------- linebreakpos option

    /**
     * Test that setting linebreakpos produces output with line breaks in JS.
     *
     * @throws Exception
     *             if test setup or execution fails
     */
    @Test
    void testMojoExecute_withLinebreakpos_jsFile() throws Exception {
        final File webappDir = tempDir.toPath().resolve("webapp-linebreak").toFile();
        webappDir.mkdirs();
        final File jsFile = webappDir.toPath().resolve("app.js").toFile();
        Files.write(jsFile.toPath(),
                "function a(x) { return x + 1; } function b(x) { return x * 2; }".getBytes(StandardCharsets.UTF_8));

        final File outputDir = tempDir.toPath().resolve("output-linebreak").toFile();
        outputDir.mkdirs();

        final var mojo = createAndConfigureMojo(webappDir, outputDir);
        MojoExtension.setVariableValueToObject(mojo, "linebreakpos", 20);
        mojo.execute();

        final File compressedJs = outputDir.toPath().resolve("app-min.js").toFile();
        Assertions.assertTrue(compressedJs.exists(), "Compressed JS with linebreakpos should be created");
    }

    // ------------------------------------------------------- CSS with gzip statistics

    /**
     * Test statistics + gzip together for a CSS file.
     *
     * @throws Exception
     *             if test setup or execution fails
     */
    @Test
    void testMojoExecute_gzipAndStatistics_cssFile() throws Exception {
        final File webappDir = tempDir.toPath().resolve("webapp-gzip-css").toFile();
        webappDir.mkdirs();
        final File cssFile = webappDir.toPath().resolve("main.css").toFile();
        Files.write(cssFile.toPath(), "body {\n  margin: 0;\n  padding: 0;\n  font-family: Arial, sans-serif;\n}\n"
                .getBytes(StandardCharsets.UTF_8));

        final File outputDir = tempDir.toPath().resolve("output-gzip-css").toFile();
        outputDir.mkdirs();

        final var mojo = createAndConfigureMojo(webappDir, outputDir);
        MojoExtension.setVariableValueToObject(mojo, "gzip", true);
        MojoExtension.setVariableValueToObject(mojo, "level", 9);
        MojoExtension.setVariableValueToObject(mojo, "statistics", true);
        mojo.execute();

        final File compressedCss = outputDir.toPath().resolve("main-min.css").toFile();
        Assertions.assertTrue(compressedCss.exists(), "Compressed CSS should be created");
        final File gzCss = outputDir.toPath().resolve("main-min.css.gz").toFile();
        Assertions.assertTrue(gzCss.exists(), "Gzipped CSS should be created");
    }

    // ------------------------------------------------------- nomunge / disableOptimizations

    /**
     * Test that nomunge=true keeps variable names unobfuscated.
     *
     * @throws Exception
     *             if test setup or execution fails
     */
    @Test
    void testMojoExecute_nomunge_doesNotObfuscate() throws Exception {
        final File webappDir = tempDir.toPath().resolve("webapp-nomunge").toFile();
        webappDir.mkdirs();
        final File jsFile = webappDir.toPath().resolve("app.js").toFile();
        Files.write(jsFile.toPath(),
                "function longFunctionName(longParamName) { return longParamName; }".getBytes(StandardCharsets.UTF_8));

        final File outputDir = tempDir.toPath().resolve("output-nomunge").toFile();
        outputDir.mkdirs();

        final var mojo = createAndConfigureMojo(webappDir, outputDir);
        MojoExtension.setVariableValueToObject(mojo, "nomunge", true);
        mojo.execute();

        final File outputFile = outputDir.toPath().resolve("app-min.js").toFile();
        Assertions.assertTrue(outputFile.exists(), "Output should exist with nomunge=true");
        final String outputContent = new String(Files.readAllBytes(outputFile.toPath()), StandardCharsets.UTF_8);
        Assertions.assertTrue(outputContent.contains("longFunctionName"),
                "With nomunge=true, function names should be preserved");
    }

    /**
     * Test that disableOptimizations=true still produces valid output.
     *
     * @throws Exception
     *             if test setup or execution fails
     */
    @Test
    void testMojoExecute_disableOptimizations_producesOutput() throws Exception {
        final File webappDir = tempDir.toPath().resolve("webapp-disableopt").toFile();
        webappDir.mkdirs();
        final File jsFile = webappDir.toPath().resolve("app.js").toFile();
        Files.write(jsFile.toPath(), "var a = 1; var b = 2; var c = a + b;".getBytes(StandardCharsets.UTF_8));

        final File outputDir = tempDir.toPath().resolve("output-disableopt").toFile();
        outputDir.mkdirs();

        final var mojo = createAndConfigureMojo(webappDir, outputDir);
        MojoExtension.setVariableValueToObject(mojo, "disableOptimizations", true);
        mojo.execute();

        Assertions.assertTrue(outputDir.toPath().resolve("app-min.js").toFile().exists(),
                "Output should exist with disableOptimizations=true");
    }

    /**
     * Test mojo execute incremental build without delta skips output.
     *
     * @throws Exception
     *             the exception
     */
    @Test
    void testMojoExecute_incrementalBuildWithoutDelta_skipsOutput() throws Exception {
        File input = directoryWithFile("incremental-no-delta", "app.js", "var value = 1;");
        File output = tempDir.toPath().resolve("incremental-no-delta-output").toFile();
        YuiCompressorMojo mojo = createAndConfigureMojo(input, output);
        setIncremental(mojo, false);

        mojo.execute();

        Assertions.assertFalse(output.toPath().resolve("app-min.js").toFile().exists());
    }

    /**
     * Test mojo execute incremental build with delta compresses and tracks output.
     *
     * @throws Exception
     *             the exception
     */
    @Test
    void testMojoExecute_incrementalBuildWithDelta_compressesAndTracksOutput() throws Exception {
        File input = directoryWithFile("incremental-delta", "app.js", "var value = 1;");
        File output = tempDir.toPath().resolve("incremental-delta-output").toFile();
        YuiCompressorMojo mojo = createAndConfigureMojo(input, output);
        setIncremental(mojo, true);

        mojo.execute();

        Assertions.assertTrue(output.toPath().resolve("app-min.js").toFile().isFile());
    }

    /**
     * Test mojo execute invalid css wraps compressor error.
     *
     * @throws Exception
     *             the exception
     */
    @Test
    void testMojoExecute_invalidCss_wrapsCompressorError() throws Exception {
        File input = directoryWithFile("invalid-css", "style.css", "body { color: red; }");
        YuiCompressorMojo mojo = createAndConfigureMojo(input, tempDir.toPath().resolve("invalid-css-output").toFile());

        try (var mocked = Mockito.mockConstruction(CssCompressor.class,
                (compressor, context) -> Mockito.doThrow(new IllegalArgumentException("unexpected token"))
                        .when(compressor).compress(ArgumentMatchers.any(Writer.class), ArgumentMatchers.anyInt()))) {
            org.apache.maven.plugin.MojoExecutionException error = Assertions
                    .assertThrows(org.apache.maven.plugin.MojoExecutionException.class, mojo::execute);
            Assertions.assertTrue(error.getCause().getMessage().contains("Unexpected characters found in CSS file"));
        }
    }

    /**
     * Test mojo execute aggregation after compression creates combined output.
     *
     * @throws Exception
     *             the exception
     */
    @Test
    void testMojoExecute_aggregationAfterCompression_createsCombinedOutput() throws Exception {
        File input = directoryWithFile("aggregate", "first.js", "var first = 1;");
        Files.writeString(input.toPath().resolve("second.js"), "var second = 2;");
        File output = tempDir.toPath().resolve("aggregate-output").toFile();
        Aggregation aggregation = new Aggregation();
        aggregation.setOutput(output.toPath().resolve("bundle.js").toFile());
        aggregation.setIncludes(new String[] { "first-min.js", "second-min.js" });
        YuiCompressorMojo mojo = createAndConfigureMojo(input, output);
        MojoExtension.setVariableValueToObject(mojo, "aggregations", new Aggregation[] { aggregation });
        MojoExtension.setVariableValueToObject(mojo, "statistics", true);
        MojoExtension.setVariableValueToObject(mojo, "gzip", true);

        mojo.execute();

        Assertions.assertTrue(aggregation.getOutput().isFile());
        Assertions.assertTrue(output.toPath().resolve("bundle.js.gz").toFile().isFile());
    }

    /**
     * Test mojo execute pre process aggregation runs before compression.
     *
     * @throws Exception
     *             the exception
     */
    @Test
    void testMojoExecute_preProcessAggregation_runsBeforeCompression() throws Exception {
        File input = directoryWithFile("pre-aggregate", "first.js", "var first = 1;");
        Files.writeString(input.toPath().resolve("second.js"), "var second = 2;");
        File output = tempDir.toPath().resolve("pre-aggregate-output").toFile();
        Aggregation aggregation = new Aggregation();
        aggregation.setOutput(input.toPath().resolve("bundle.js").toFile());
        aggregation.setIncludes(new String[] { "first.js", "second.js" });
        YuiCompressorMojo mojo = createAndConfigureMojo(input, output);
        MojoExtension.setVariableValueToObject(mojo, "aggregations", new Aggregation[] { aggregation });
        MojoExtension.setVariableValueToObject(mojo, "preProcessAggregates", true);

        mojo.execute();

        Assertions.assertTrue(aggregation.getOutput().isFile());
        Assertions.assertTrue(output.toPath().resolve("bundle-min.js").toFile().isFile());
        Assertions.assertFalse(output.toPath().resolve("bundle.js").toFile().exists());
    }

    /**
     * Test mojo execute aggregation statistics covers created and missing outputs.
     *
     * @throws Exception
     *             the exception
     */
    @Test
    void testMojoExecute_aggregationStatisticsCoversCreatedAndMissingOutputs() throws Exception {
        File input = directoryWithFile("aggregate-statistics", "source.js", "var source = 1;");
        File output = tempDir.toPath().resolve("aggregate-statistics-output").toFile();
        Aggregation created = new Aggregation();
        created.setOutput(output.toPath().resolve("created.js").toFile());
        created.setIncludes(new String[] { "source-min.js" });
        Aggregation missing = new Aggregation();
        missing.setOutput(output.toPath().resolve("missing.js").toFile());
        missing.setIncludes(new String[0]);
        YuiCompressorMojo mojo = createAndConfigureMojo(input, output);
        MojoExtension.setVariableValueToObject(mojo, "aggregations", new Aggregation[] { created, missing });
        MojoExtension.setVariableValueToObject(mojo, "statistics", true);

        mojo.execute();

        Assertions.assertTrue(created.getOutput().isFile());
        Assertions.assertFalse(missing.getOutput().exists());
    }

    /**
     * Directory with file.
     *
     * @param directory
     *            the directory
     * @param fileName
     *            the file name
     * @param content
     *            the content
     *
     * @return the file
     *
     * @throws Exception
     *             the exception
     */
    private File directoryWithFile(String directory, String fileName, String content) throws Exception {
        File result = tempDir.toPath().resolve(directory).toFile();
        Files.createDirectories(result.toPath());
        Files.writeString(result.toPath().resolve(fileName), content);
        return result;
    }

    /**
     * Set incremental.
     *
     * @param mojo
     *            the mojo
     * @param hasDelta
     *            the has delta
     *
     * @throws Exception
     *             the exception
     */
    private void setIncremental(YuiCompressorMojo mojo, boolean hasDelta) throws Exception {
        BuildContext legacy = Mockito.mock(BuildContext.class);
        Mockito.when(legacy.isIncremental()).thenReturn(true);
        Mockito.when(legacy.hasDelta(ArgumentMatchers.any(File.class))).thenReturn(hasDelta);
        Scanner scanner = Mockito.mock(Scanner.class);
        Mockito.when(legacy.newScanner(ArgumentMatchers.any(File.class))).thenReturn(scanner);
        Mockito.when(scanner.getIncludedFiles()).thenReturn(new String[] { "app.js" });
        Mockito.lenient().when(legacy.newFileOutputStream(ArgumentMatchers.any(File.class)))
                .thenAnswer(inv -> Files.newOutputStream(((File) inv.getArgument(0)).toPath()));
        MojoExtension.setVariableValueToObject(mojo, "buildContext", new DefaultBuildContext(legacy,
                Mockito.mock(BuildConnection.class), Mockito.mock(LegacySupport.class)));
    }

    // ----------------------------------------------------------- helper methods

    /**
     * Creates a YuiCompressorMojo configured with a mock build context, messages, source and output directories.
     *
     * @param warSourceDirectory
     *            the webapp source directory
     * @param webappDirectory
     *            the webapp output directory
     *
     * @return configured mojo instance
     *
     * @throws Exception
     *             if field injection fails
     */
    private YuiCompressorMojo createAndConfigureMojo(File warSourceDirectory, File webappDirectory) throws Exception {
        final var mojo = new YuiCompressorMojo();
        final var buildContext = buildDefaultBuildContext();
        MojoExtension.setVariableValueToObject(mojo, "buildContext", buildContext);
        MojoExtension.setVariableValueToObject(mojo, "messages", buildMessages());
        MojoExtension.setVariableValueToObject(mojo, "encoding", "UTF-8");
        MojoExtension.setVariableValueToObject(mojo, "suffix", "-min");
        MojoExtension.setVariableValueToObject(mojo, "nosuffix", false);
        MojoExtension.setVariableValueToObject(mojo, "linebreakpos", -1);
        MojoExtension.setVariableValueToObject(mojo, "nocompress", false);
        MojoExtension.setVariableValueToObject(mojo, "nomunge", false);
        MojoExtension.setVariableValueToObject(mojo, "preserveAllSemiColons", false);
        MojoExtension.setVariableValueToObject(mojo, "disableOptimizations", false);
        MojoExtension.setVariableValueToObject(mojo, "force", false);
        MojoExtension.setVariableValueToObject(mojo, "gzip", false);
        MojoExtension.setVariableValueToObject(mojo, "level", 9);
        MojoExtension.setVariableValueToObject(mojo, "statistics", false);
        MojoExtension.setVariableValueToObject(mojo, "preProcessAggregates", false);
        MojoExtension.setVariableValueToObject(mojo, "useSmallestFile", false);
        MojoExtension.setVariableValueToObject(mojo, "skip", false);
        MojoExtension.setVariableValueToObject(mojo, "jswarn", false);
        MojoExtension.setVariableValueToObject(mojo, "failOnWarning", false);
        MojoExtension.setVariableValueToObject(mojo, "excludeResources", true);
        MojoExtension.setVariableValueToObject(mojo, "excludeWarSourceDirectory", false);
        MojoExtension.setVariableValueToObject(mojo, "warSourceDirectory", warSourceDirectory);
        MojoExtension.setVariableValueToObject(mojo, "webappDirectory", webappDirectory);
        MojoExtension.setVariableValueToObject(mojo, "outputDirectory", tempDir.toPath().resolve("classes").toFile());
        MojoExtension.setVariableValueToObject(mojo, "sourceDirectory",
                tempDir.toPath().resolve("nonexistent-source").toFile());
        MojoExtension.setVariableValueToObject(mojo, "resources", List.of());
        return mojo;
    }

    /**
     * Creates a bare YuiCompressorMojo with the build context and messages injected.
     *
     * @return mojo with build context and messages
     *
     * @throws Exception
     *             if field injection fails
     */
    private YuiCompressorMojo createMojoWithBuildContext() throws Exception {
        final var mojo = new YuiCompressorMojo();
        MojoExtension.setVariableValueToObject(mojo, "buildContext", buildDefaultBuildContext());
        MojoExtension.setVariableValueToObject(mojo, "messages", buildMessages());
        return mojo;
    }

    /**
     * Creates a mocked Plexus messages instance suitable for direct mojo tests.
     *
     * @return configured messages instance
     */
    private Messages buildMessages() {
        final Messages messages = Mockito.mock(Messages.class);
        final MessageBuilder messageBuilder = Mockito.mock(MessageBuilder.class);

        Mockito.lenient().when(messages.warning(ArgumentMatchers.any(Path.class))).thenReturn(messageBuilder);
        Mockito.lenient().when(messages.error(ArgumentMatchers.any(Path.class))).thenReturn(messageBuilder);

        return messages;
    }

    /**
     * Builds a {@link DefaultBuildContext} backed by a lenient mock of the sonatype legacy {@link BuildContext}.
     *
     * @return a ready-to-use DefaultBuildContext
     *
     * @throws Exception
     *             if mocking fails
     */
    private DefaultBuildContext buildDefaultBuildContext() throws Exception {
        final BuildContext legacyCtx = Mockito.mock(BuildContext.class);
        final BuildConnection connection = Mockito.mock(BuildConnection.class);
        final LegacySupport legacySupport = Mockito.mock(LegacySupport.class);
        Mockito.lenient().when(legacyCtx.newFileOutputStream(ArgumentMatchers.any(File.class)))
                .thenAnswer(inv -> Files.newOutputStream(((File) inv.getArgument(0)).toPath()));
        return new DefaultBuildContext(legacyCtx, connection, legacySupport);
    }

    /**
     * Reads a private or protected field value by walking the class hierarchy.
     *
     * @param target
     *            the object to inspect
     * @param fieldName
     *            the field name
     *
     * @return the field value
     */
    @SuppressWarnings("unused")
    private static Object getField(Object target, String fieldName) {
        try {
            Class<?> clazz = target.getClass();
            Field field = null;
            while (clazz != null) {
                try {
                    field = clazz.getDeclaredField(fieldName);
                    break;
                } catch (NoSuchFieldException e) {
                    clazz = clazz.getSuperclass();
                }
            }
            if (field == null) {
                throw new NoSuchFieldException(fieldName);
            }
            field.setAccessible(true);
            return field.get(target);
        } catch (NoSuchFieldException | IllegalAccessException e) {
            throw new RuntimeException("Cannot get field '" + fieldName + "'", e);
        }
    }
}
