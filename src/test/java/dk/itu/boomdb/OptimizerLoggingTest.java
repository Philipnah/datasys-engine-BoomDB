package dk.itu.boomdb;

import static dk.itu.boomdb.Exercise10TestApi.drain;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;
import org.apache.logging.log4j.core.impl.Log4jLogEvent;
import org.apache.logging.log4j.message.SimpleMessage;
import org.apache.logging.log4j.util.SortedArrayStringMap;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class OptimizerLoggingTest {
    @ParameterizedTest
    @ValueSource(strings = {"CsvLog", "Console"})
    void configuredLayoutsLabelExistingContextFieldsWithoutDuplicatingThem(String appenderName) {
        var context = new SortedArrayStringMap();
        context.putValue("sessionId", "session-test");
        context.putValue("statementNumber", "7");
        var event = Log4jLogEvent.newBuilder().setTimeMillis(1_798_000_000_000L)
                .setContextData(context).setThreadId(42).setLevel(Level.DEBUG)
                .setLoggerName(GreedyJoinOrder.class.getName())
                .setMessage(new SimpleMessage("event=JOIN_CANDIDATE estRows=10000000")).build();
        var configuration = ((LoggerContext) LogManager.getContext(false)).getConfiguration();
        String line = configuration.getAppender(appenderName).getLayout().toSerializable(event).toString();
        String[] fields = line.stripTrailing().split(",", -1);
        assertEquals(7, fields.length);
        assertTrue(fields[0].matches("timestamp=\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}\\.\\d{3}"));
        assertEquals("sessionId=session-test", fields[1]);
        assertEquals("7", fields[2]);
        assertEquals("threadId=42", fields[3]);
        assertEquals("event=JOIN_CANDIDATE estRows=10000000", fields[6]);
    }

    @ParameterizedTest
    @CsvSource({"1.0E7, 10000000", "1.0E-7, 0.00000010", "1.25, 1.25", "0.0, 0.0"})
    void candidateAndExecutedJoinEstimatesUsePlainDecimals(double estimate, String expected) {
        List<String> messages = new ArrayList<>();
        var root = ((LoggerContext) LogManager.getContext(false)).getConfiguration().getRootLogger();
        var appender = new AbstractAppender("plain-estimate-test", null, null, false, Property.EMPTY_ARRAY) {
            @Override
            public void append(LogEvent event) {
                if (event.getLoggerName().equals(GreedyJoinOrder.class.getName())
                        || event.getLoggerName().equals(HashJoinOperator.class.getName())) {
                    messages.add(event.getMessage().getFormattedMessage());
                }
            }
        };
        appender.start();
        root.addAppender(appender, null, null);
        try {
            // NDV 1 and one right row make the hand-picked estimate pass through unchanged.
            var tables = List.of("left", "right").stream().map(name -> new TableCatalog(name,
                    List.of(new ColumnSpec(name + "_key", ColumnType.LONG)), 0,
                    List.of(new PartitionMetadata(0, "p", 1,
                            List.of(new ColumnStatistics(name + "_key", "1", "1", 1L)))))).toList();
            var order = GreedyJoinOrder.choose(new SelectStatement(List.of("left", "right"), List.of(),
                    List.of(new JoinPredicate("left_key", "right_key"))), tables,
                    Map.of("left", estimate, "right", 1.0));
            assertEquals(estimate, order.steps().getFirst().estimatedRows());
            var join = new HashJoinOperator(new TestListOperator(List.of()), new TestListOperator(List.of()),
                    0, 0, 1, List.of("left", "right"), List.of("left"), List.of("right"),
                    order.steps().getFirst().estimatedRows());
            assertEquals(List.of(), drain(join));
        } finally {
            root.removeAppender(appender.getName());
            appender.stop();
        }
        assertEquals(2, messages.size());
        for (String message : messages) {
            assertEquals(expected, message.split("estRows=", 2)[1].split(" ", 2)[0], message);
        }
    }

    @Test
    void javaApiIdentifiersKeepOptimizerMessagesInOneCsvField(@TempDir Path directory) throws Exception {
        StorageEngine storage = new StorageEngine(directory.resolve("db"));
        String column = "left,\"\nkey";
        storage.createTable("left,table", List.of(new ColumnSpec(column, ColumnType.LONG)));
        storage.createTable("right_table", List.of(new ColumnSpec("right_key", ColumnType.LONG)));
        Path csv = directory.resolve("one.csv");
        Files.writeString(csv, "1\n");
        storage.copyFile("left,table", csv.toString());
        storage.copyFile("right_table", csv.toString());
        SelectStatement statement = new SelectStatement(List.of("left,table", "right_table"),
                List.of(), List.of(new JoinPredicate(column, "right_key")));
        new Binder(storage).bind(statement);

        List<String> messages = new ArrayList<>();
        var root = ((LoggerContext) LogManager.getContext(false)).getConfiguration().getRootLogger();
        var appender = new AbstractAppender("optimizer-identifier-test", null, null, false,
                Property.EMPTY_ARRAY) {
            @Override
            public void append(LogEvent event) {
                String message = event.getMessage().getFormattedMessage();
                if (message.contains("joinOrder=") || message.contains("event=JOIN_CANDIDATE")
                        || event.getLoggerName().equals(HashJoinOperator.class.getName())) {
                    messages.add(message);
                }
            }
        };
        appender.start();
        root.addAppender(appender, null, null);
        try {
            assertEquals(List.of("1,1"), Exercise10TestData.sortedRows(drain(new Planner(storage).plan(statement))));
        } finally {
            root.removeAppender(appender.getName());
            appender.stop();
        }

        assertEquals(3, messages.size());
        for (String message : messages) {
            assertFalse(message.contains(","), message);
            assertFalse(message.contains("\""), message);
            assertFalse(message.contains("\n") || message.contains("\r"), message);
        }
    }
}
