package com.komus.loganalyzer.filter;

import com.komus.loganalyzer.model.LogEntry;
import com.komus.loganalyzer.model.LogIncident;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class IncidentExplainerTest {

    @Test
    void explainsNoSuchMessageWithCodeAndLocale() {
        LogIncident incident = new LogIncident(
                LogEntry.parsed(1, "ERROR", "DefaultIndexerWorker", "12:00", "failed to process index items due to PK 10000000000001"),
                Arrays.asList("com.example.IndexerException: Failed to index item with PK 10000000000001"),
                "Caused by: org.springframework.context.NoSuchMessageException: No message found under code 'text.history.order.status.display.PROGRESS' for locale 'ru'.",
                2);
        String text = IncidentExplainer.explain(incident);
        assertTrue(text.contains("Не найден текст сообщения по коду 'text.history.order.status.display.PROGRESS'"));
        assertTrue(text.contains("индексация"));
        assertFalse(text.contains("10000000000001"));
    }

    @Test
    void explainsRetryableQueueMessage() {
        LogIncident incident = new LogIncident(
                LogEntry.parsed(1, "ERROR", "KomusDefaultMQConsumerService", "12:00", "Error"),
                Arrays.asList("java.util.concurrent.ExecutionException: ru.komus.amqpservices.consumer.exception.RetryableMessageProcessingException: Message contains '3' records (items) which can be processed in the new retry"),
                "", 0);
        String text = IncidentExplainer.explain(incident);
        assertTrue(text.contains("очереди"));
        assertTrue(text.contains("3"));
        assertTrue(text.contains("retry"));
    }

    @Test
    void fallbackUsesExceptionTypeAndShortMessage() {
        LogIncident incident = new LogIncident(
                LogEntry.parsed(1, "ERROR", "svc", "12:00", "something happened"),
                Collections.<String>emptyList(),
                "Caused by: java.lang.IllegalStateException: bad state for item 10000000000001", 0);
        String text = IncidentExplainer.explain(incident);
        assertTrue(text.contains("Исключение IllegalStateException"));
        assertTrue(text.contains("bad state"));
        assertFalse(text.contains("10000000000001"));
    }

    @Test
    void fallbackWithoutExceptionUsesLoggerAndMessage() {
        LogIncident incident = new LogIncident(
                LogEntry.parsed(1, "ERROR", "Editor", "12:00", "Could not find editor: java.lang.Long"),
                Collections.<String>emptyList(), "", 0);
        assertTrue(IncidentExplainer.explain(incident).contains("редактор"));
    }
}
