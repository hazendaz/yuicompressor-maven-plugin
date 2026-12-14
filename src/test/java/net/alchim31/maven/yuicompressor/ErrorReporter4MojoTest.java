/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * See LICENSE file for details.
 *
 * Copyright 2012-2026 Hazendaz.
 */
package net.alchim31.maven.yuicompressor;

import java.nio.file.Path;

import org.apache.maven.plugin.logging.Log;
import org.codehaus.plexus.build.messages.MessageBuilder;
import org.codehaus.plexus.build.messages.Messages;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mozilla.javascript.EvaluatorException;

/**
 * Tests for {@link ErrorReporter4Mojo}.
 */
@ExtendWith(MockitoExtension.class)
class ErrorReporter4MojoTest {

    /** Maven plugin log (mocked). */
    @Mock
    private Log log;

    /** Plexus messages (mocked). */
    @Mock
    private Messages messages;

    /** Plexus error message builder (mocked). */
    @Mock
    private MessageBuilder errorBuilder;

    /** Plexus warning message builder (mocked). */
    @Mock
    private MessageBuilder warningBuilder;

    /**
     * Instantiates a new error reporter4 mojo test.
     */
    ErrorReporter4MojoTest() {
    }

    /**
     * Creates an error reporter with the supplied warning configuration.
     *
     * @param acceptWarn
     *            whether warnings are accepted
     *
     * @return the error reporter
     */
    private ErrorReporter4Mojo createReporter(boolean acceptWarn) {
        return new ErrorReporter4Mojo(log, acceptWarn, messages);
    }

    // ------------------------------------------------------------------ error

    /**
     * Test that {@code error()} increments the error counter.
     */
    @Test
    void testError_incrementsErrorCount() {
        final var reporter = createReporter(true);
        reporter.error("msg", "src.js", 1, "lineSource", 0);
        Assertions.assertEquals(1, reporter.getErrorCnt());
    }

    /**
     * Test that {@code error()} delegates to the Maven log.
     */
    @Test
    void testError_logsToMavenLog() {
        final var reporter = createReporter(true);
        reporter.error("msg", "src.js", 2, "lineSource", 5);
        Mockito.verify(log).error(Mockito.anyString());
    }

    /**
     * Test that {@code error()} notifies Plexus with the correct diagnostic.
     */
    @Test
    void testError_addsMessagesDiagnostic() {
        final var file = Path.of("src.js");
        Mockito.when(messages.error(file)).thenReturn(errorBuilder);
        Mockito.when(errorBuilder.line(Mockito.anyInt())).thenReturn(errorBuilder);
        Mockito.when(errorBuilder.column(Mockito.anyInt())).thenReturn(errorBuilder);

        final var reporter = createReporter(true);
        reporter.setFile(file.toFile());
        reporter.error("msg", "src.js", 3, "lineSource", 1);

        Mockito.verify(messages).error(file);
        Mockito.verify(errorBuilder).line(3);
        Mockito.verify(errorBuilder).column(1);
        Mockito.verify(errorBuilder).create("msg");
    }

    /**
     * Test that multiple {@code error()} calls accumulate the error count.
     */
    @Test
    void testError_multipleCallsAccumulateCount() {
        final var reporter = createReporter(true);
        reporter.error("e1", null, 1, null, 0);
        reporter.error("e2", null, 2, null, 0);
        reporter.error("e3", null, 3, null, 0);
        Assertions.assertEquals(3, reporter.getErrorCnt());
    }

    // --------------------------------------------------------------- warning

    /**
     * Test that {@code warning()} increments the warning counter when warnings are accepted.
     */
    @Test
    void testWarning_whenAcceptWarnTrue_incrementsWarningCount() {
        final var reporter = createReporter(true);
        reporter.warning("warn", "src.js", 1, "lineSource", 0);
        Assertions.assertEquals(1, reporter.getWarningCnt());
    }

    /**
     * Test that {@code warning()} notifies the log when warnings are accepted.
     */
    @Test
    void testWarning_whenAcceptWarnTrue_logsWarning() {
        final var reporter = createReporter(true);
        reporter.warning("warn", "src.js", 1, "lineSource", 0);
        Mockito.verify(log).warn(Mockito.anyString());
    }

    /**
     * Test that {@code warning()} notifies Plexus with the correct diagnostic.
     */
    @Test
    void testWarning_whenAcceptWarnTrue_addsMessagesDiagnostic() {
        final var file = Path.of("src.js");
        Mockito.when(messages.warning(file)).thenReturn(warningBuilder);
        Mockito.when(warningBuilder.line(Mockito.anyInt())).thenReturn(warningBuilder);
        Mockito.when(warningBuilder.column(Mockito.anyInt())).thenReturn(warningBuilder);

        final var reporter = createReporter(true);
        reporter.setFile(file.toFile());
        reporter.warning("warn", "src.js", 7, "lineSource", 2);

        Mockito.verify(messages).warning(file);
        Mockito.verify(warningBuilder).line(7);
        Mockito.verify(warningBuilder).column(2);
        Mockito.verify(warningBuilder).create("warn");
    }

    /**
     * Test that {@code warning()} does NOT increment the counter when warnings are suppressed.
     */
    @Test
    void testWarning_whenAcceptWarnFalse_doesNotIncrementCount() {
        final var reporter = createReporter(false);
        reporter.warning("warn", "src.js", 1, "lineSource", 0);
        Assertions.assertEquals(0, reporter.getWarningCnt());
    }

    /**
     * Test that {@code warning()} does NOT log anything when warnings are suppressed.
     */
    @Test
    void testWarning_whenAcceptWarnFalse_doesNotLog() {
        final var reporter = createReporter(false);
        reporter.warning("warn", "src.js", 1, "lineSource", 0);
        Mockito.verify(log, Mockito.never()).warn(Mockito.anyString());
    }

    /**
     * Test that {@code warning()} does NOT notify Plexus when warnings are suppressed.
     */
    @Test
    void testWarning_whenAcceptWarnFalse_doesNotNotifyMessages() {
        final var reporter = createReporter(false);
        reporter.setFile(Path.of("src.js").toFile());
        reporter.warning("warn", "src.js", 1, "lineSource", 0);
        Mockito.verifyNoInteractions(messages);
    }

    // ---------------------------------------------------------- runtimeError

    /**
     * Test that {@code runtimeError()} throws an {@link EvaluatorException}.
     */
    @Test
    void testRuntimeError_throwsEvaluatorException() {
        final var reporter = createReporter(true);
        Assertions.assertThrows(EvaluatorException.class,
                () -> reporter.runtimeError("runtime", "src.js", 1, "lineSource", 0));
    }

    /**
     * Test that {@code runtimeError()} also increments the error counter before throwing.
     */
    @Test
    void testRuntimeError_incrementsErrorCount() {
        final var reporter = createReporter(true);
        try {
            reporter.runtimeError("runtime", "src.js", 1, "lineSource", 0);
        } catch (EvaluatorException ignored) {
            // expected
        }
        Assertions.assertEquals(1, reporter.getErrorCnt());
    }

    // ---------------------------------------------------- setDefaultFileName

    /**
     * Test that {@code setDefaultFileName()} retains a non-empty name.
     */
    @Test
    void testSetDefaultFileName_nonEmpty_usedInMessage() {
        final var reporter = createReporter(true);
        reporter.setDefaultFileName("myFile.js");

        reporter.error("oops", null, 1, null, 0);

        Mockito.verify(log).error(Mockito.contains("myFile.js"));
    }

    /**
     * Test that {@code setDefaultFileName("")} effectively clears the filename.
     */
    @Test
    void testSetDefaultFileName_empty_clearsDefaultName() {
        final var reporter = createReporter(true);
        reporter.setDefaultFileName("myFile.js");
        reporter.setDefaultFileName("");

        reporter.error("oops", null, 1, null, 0);

        Mockito.verify(log).error(Mockito.<CharSequence> argThat(message -> !message.toString().contains("myFile.js")));
    }

    // -------------------------------------------------------- message format

    /**
     * Test that the formatted message includes sourceName, line, column and message text.
     */
    @Test
    void testMessageFormat_includesSourceLineColumn() {
        final var reporter = createReporter(true);

        reporter.error("bad syntax", "app.js", 10, "var x =", 4);

        Mockito.verify(log)
                .error(Mockito.<CharSequence> argThat(
                        message -> message.toString().contains("app.js") && message.toString().contains("10")
                                && message.toString().contains("4") && message.toString().contains("bad syntax")));
    }

    /**
     * Test that the formatted message includes the lineSource on a new line when non-empty.
     */
    @Test
    void testMessageFormat_includesLineSource() {
        final var reporter = createReporter(true);

        reporter.error("msg", "a.js", 1, "var x = $bad;", 0);

        Mockito.verify(log).error(Mockito.contains("var x = $bad;"));
    }

    /**
     * Test that a null or empty message is replaced with "unknown error".
     */
    @Test
    void testMessageFormat_nullMessage_showsUnknownError() {
        final var reporter = createReporter(true);

        reporter.error(null, "a.js", 1, null, 0);

        Mockito.verify(log).error(Mockito.contains("unknown error"));
    }

    /**
     * Test that a null sourceName falls back to the default filename (if set).
     */
    @Test
    void testMessageFormat_nullSourceName_usesDefaultFilename() {
        final var reporter = createReporter(true);
        reporter.setDefaultFileName("fallback.js");

        reporter.error("err", null, 5, null, 0);

        Mockito.verify(log).error(Mockito.contains("fallback.js"));
    }

    /**
     * Test that when both sourceName and defaultFilename are null/empty, no location prefix is added.
     */
    @Test
    void testMessageFormat_noSourceAtAll_onlyMessageText() {
        final var reporter = createReporter(true);

        reporter.error("just the error", null, 1, null, 0);

        Mockito.verify(log).error(Mockito.<CharSequence> argThat(
                message -> !message.toString().contains("null") && message.toString().contains("just the error")));
    }

    // ---------------------------------------------------------------- setFile

    /**
     * Test that {@code setFile()} updates the source file used when reporting diagnostics.
     */
    @Test
    void testSetFile_updatesSourceFileForMessages() {
        final var file1 = Path.of("first.js");
        final var file2 = Path.of("second.js");

        Mockito.when(messages.error(file1)).thenReturn(errorBuilder);
        Mockito.when(messages.error(file2)).thenReturn(errorBuilder);
        Mockito.when(errorBuilder.line(Mockito.anyInt())).thenReturn(errorBuilder);
        Mockito.when(errorBuilder.column(Mockito.anyInt())).thenReturn(errorBuilder);

        final var reporter = createReporter(true);

        reporter.setFile(file1.toFile());
        reporter.error("e", null, 1, null, 0);

        Mockito.verify(messages).error(file1);

        reporter.setFile(file2.toFile());
        reporter.error("e", null, 2, null, 0);

        Mockito.verify(messages).error(file2);
    }

    // --------------------------------------------------------------- counters

    /**
     * Test that both error and warning counts start at zero.
     */
    @Test
    void testInitialCountersAreZero() {
        final var reporter = createReporter(true);
        Assertions.assertEquals(0, reporter.getErrorCnt());
        Assertions.assertEquals(0, reporter.getWarningCnt());
    }

    /**
     * Test that error and warning counters are independent.
     */
    @Test
    void testErrorAndWarningCountersAreIndependent() {
        final var reporter = createReporter(true);
        reporter.error("e", null, 1, null, 0);
        reporter.warning("w", null, 2, null, 0);
        Assertions.assertEquals(1, reporter.getErrorCnt());
        Assertions.assertEquals(1, reporter.getWarningCnt());
    }
}
