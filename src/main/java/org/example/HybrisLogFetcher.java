package org.example;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import okhttp3.*;

import java.awt.Desktop;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Программа для получения логов из HAC, фильтрации ошибок и сохранения в файл.
 * Использует базовую аутентификацию (Basic Auth).
 * Дата в имени файла лога подставляется автоматически (текущая дата).
 */
public class HybrisLogFetcher {

    // ===== НАСТРОЙКИ =====
    private static final String HAC_URL = "https://u5w-s-hybris1.komus.net:9002/hac/console/scripting/execute";
    private static final String USERNAME = "agvlasov_t";      // замените
    private static final String PASSWORD = "LNtxvg1L";    // замените
    // Сколько строк лога читать (tail -n)
    private static final int TAIL_LINES = 50000;
    // =====================

    public static void main(String[] args) {
        try {
            // 1. Получить ответ от HAC
            String responseBody = fetchLogs();

            // 2. Проверить, что ответ – JSON
            if (responseBody == null || responseBody.trim().isEmpty()) {
                System.out.println("Ответ пустой.");
                return;
            }
            if (!responseBody.trim().startsWith("{")) {
                System.out.println("Ответ не является JSON. Первые 500 символов:");
                System.out.println(responseBody.substring(0, Math.min(500, responseBody.length())));
                return;
            }

            // 3. Извлечь поле outputText
            ObjectMapper mapper = new ObjectMapper();
            JsonNode root = mapper.readTree(responseBody);
            String outputText = root.path("outputText").asText();

            if (outputText.isEmpty()) {
                System.out.println("Поле outputText пустое. Возможно, лог-файл не существует.");
                return;
            }

            // 4. Разбить на строки
            String[] lines = outputText.split("\n");

            // 5. Распарсить и отфильтровать ошибки
            List<LogEntry> errorEntries = new ArrayList<>();

            // Регулярки для разбора логов
            Pattern logPattern = Pattern.compile(
                    "^(INFO|WARN|ERROR|DEBUG)\\s*\\|\\s*(\\S+)\\s*\\|\\s*(\\S+)\\s*\\|\\s*([\\d/:\\s.]+)\\s*\\|\\s*(.*)$"
            );
            Pattern bracketPattern = Pattern.compile(
                    "^(INFO|WARN|ERROR|DEBUG)\\s*\\|\\s*(\\S+)\\s*\\|\\s*(\\S+)\\s*\\|\\s*(\\S+)\\s*\\|\\s*(\\[.*?\\]\\s*.*)$"
            );
            // Ключевые слова ошибок
            Pattern errorKeyword = Pattern.compile(
                    "caused by|exception|error|fatal|stack trace|unmarshal|fault|saxparseexception|invalid content|error occurred",
                    Pattern.CASE_INSENSITIVE
            );
            // Признак стектрейса
            Pattern stackTraceLine = Pattern.compile(
                    "^\\s*at\\s+|\\bat\\s+(com\\.|org\\.|java\\.|sun\\.|de\\.|net\\.|ru\\.)|\\u2026",
                    Pattern.CASE_INSENSITIVE
            );

            for (int i = 0; i < lines.length; i++) {
                String line = lines[i].trim();
                if (line.isEmpty()) continue;

                java.util.regex.Matcher m = logPattern.matcher(line);
                if (!m.matches()) {
                    m = bracketPattern.matcher(line);
                }

                if (m.matches()) {
                    String level = m.group(1);
                    String timestamp = m.group(4);
                    String message = m.group(5).trim();

                    if (errorKeyword.matcher(message).find()) {
                        if (!stackTraceLine.matcher(message).find()) {
                            errorEntries.add(new LogEntry(i, level, timestamp, message));
                        }
                    }
                } else {
                    // Строка не распарсилась – проверяем как сырую
                    if (errorKeyword.matcher(line).find() && !stackTraceLine.matcher(line).find()) {
                        errorEntries.add(new LogEntry(i, "RAW", "", line));
                    }
                }
            }

            // 6. Сортировка от свежих к старым (по убыванию индекса)
            errorEntries.sort((a, b) -> Integer.compare(b.index, a.index));

            // 7. Формирование итогового текста
            StringBuilder result = new StringBuilder();
            result.append("=== ОШИБКИ (стектрейс удалён, свежие → старые) ===\n");
            if (errorEntries.isEmpty()) {
                result.append("(ошибок не найдено)\n");
            } else {
                for (LogEntry entry : errorEntries) {
                    if (!entry.timestamp.isEmpty()) {
                        result.append(String.format("[%d] %s | %s | %s\n",
                                entry.index, entry.timestamp, entry.level, entry.message));
                    } else {
                        result.append(String.format("[%d] %s\n", entry.index, entry.message));
                    }
                }
            }

            // 8. Сохранить в файл с датой/временем
            String fileName = "error_logs_" +
                    LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss")) +
                    ".txt";
            Path filePath = Paths.get(fileName);
            Files.write(filePath, result.toString().getBytes());
            System.out.println("Лог ошибок сохранён в файл: " + filePath.toAbsolutePath());

            // 9. Открыть файл в блокноте (Windows) или системном редакторе
            String os = System.getProperty("os.name").toLowerCase();
            if (os.contains("win")) {
                // Windows: запускаем блокнот
                Runtime.getRuntime().exec(new String[]{"notepad.exe", filePath.toAbsolutePath().toString()});
                System.out.println("Файл открыт в блокноте.");
            } else if (Desktop.isDesktopSupported()) {
                // Linux / Mac: используем Desktop API
                Desktop.getDesktop().open(filePath.toFile());
                System.out.println("Файл открыт в системном редакторе.");
            } else {
                System.out.println("Не удалось открыть файл автоматически. Откройте вручную: " + filePath.toAbsolutePath());
            }

        } catch (Exception e) {
            System.err.println("Произошла ошибка:");
            e.printStackTrace();
        }
    }

    /**
     * Выполняет POST-запрос к HAC, возвращает тело ответа (JSON).
     */
    private static String fetchLogs() throws IOException {
        OkHttpClient client = new OkHttpClient.Builder()
                .followRedirects(true)
                .build();

        // Формируем дату в формате yyyyMMdd (например, 20260803)
        String today = LocalDate.now().format(DateTimeFormatter.ofPattern("yyyyMMdd"));
        // Формируем тело запроса с динамической датой
        String script = "println \"tail -n " + TAIL_LINES + " ../../../../log/tomcat/console-" + today + ".log\".execute().text";
        String body = "script=" + urlEncode(script) + "&scriptType=groovy&commit=false";

        Request request = new Request.Builder()
                .url(HAC_URL)
                .post(RequestBody.create(body, MediaType.parse("application/x-www-form-urlencoded; charset=UTF-8")))
                .addHeader("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
                .addHeader("Accept", "application/json")
                .addHeader("X-Requested-With", "XMLHttpRequest")
                .addHeader("Authorization", Credentials.basic(USERNAME, PASSWORD))
                .addHeader("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
                .build();

        try (Response response = client.newCall(request).execute()) {
            if (!response.isSuccessful()) {
                String errorBody = response.body() != null ? response.body().string() : "";
                System.err.println("HTTP ошибка: " + response.code());
                System.err.println("Тело ошибки: " + errorBody);
                throw new IOException("Unexpected code " + response);
            }
            return response.body().string();
        }
    }

    /**
     * Простая URL-кодировка для символов, которые могут быть опасны в запросе.
     * (Заменяем пробелы, кавычки, слеши и т.д.)
     */
    private static String urlEncode(String s) {
        // Используем стандартный URLEncoder, но для Groovy-скрипта это надёжнее.
        try {
            return java.net.URLEncoder.encode(s, "UTF-8");
        } catch (java.io.UnsupportedEncodingException e) {
            return s; // никогда не случится
        }
    }

    /**
     * Вспомогательный класс для хранения записи лога.
     */
    static class LogEntry {
        int index;
        String level;
        String timestamp;
        String message;

        LogEntry(int index, String level, String timestamp, String message) {
            this.index = index;
            this.level = level;
            this.timestamp = timestamp;
            this.message = message;
        }
    }
}