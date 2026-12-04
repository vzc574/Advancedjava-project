package et.epl.i18n;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.MessageFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * messages.properties (English) and messages_am.properties (Amharic) must have exactly the same keys, every value must
 * be a valid MessageFormat text, and every key used in the templates, in Msg.t(...) and in DTO messages must exist.
 * No database needed.
 */
class I18nKeysTest {

    private static final Path MAIN = Path.of("src/main");

    static Properties load(String name) throws IOException {
        Properties p = new Properties();
        try (InputStream in = I18nKeysTest.class.getClassLoader().getResourceAsStream(name)) {
            assertThat(in).as(name + " on the classpath").isNotNull();
            p.load(new InputStreamReader(in, StandardCharsets.UTF_8));
        }
        return p;
    }

    @Test
    void bothLanguagesHaveTheSameKeys() throws IOException {
        Set<String> en = new TreeSet<>(load("messages.properties").stringPropertyNames());
        Set<String> am = new TreeSet<>(load("messages_am.properties").stringPropertyNames());

        Set<String> onlyEnglish = new TreeSet<>(en);
        onlyEnglish.removeAll(am);
        Set<String> onlyAmharic = new TreeSet<>(am);
        onlyAmharic.removeAll(en);

        assertThat(onlyEnglish).as("keys missing in messages_am.properties").isEmpty();
        assertThat(onlyAmharic).as("keys missing in messages.properties").isEmpty();
        assertThat(en).hasSizeGreaterThan(1000);
    }

    @Test
    void everyValueIsAValidMessageFormat() throws IOException {
        for (String file : List.of("messages.properties", "messages_am.properties")) {
            Properties p = load(file);
            List<String> broken = new ArrayList<>();
            for (String key : p.stringPropertyNames()) {
                try {
                    new MessageFormat(p.getProperty(key), Locale.ENGLISH).format(new Object[]{"a", "b", "c", "d", "e", "f"});
                } catch (IllegalArgumentException e) {
                    broken.add(key + " (" + e.getMessage() + ")");
                }
            }
            assertThat(broken).as("invalid MessageFormat values in " + file).isEmpty();
        }
    }

    @Test
    void everyKeyUsedInTheCodeExists() throws IOException {
        Set<String> keys = load("messages.properties").stringPropertyNames();
        Set<String> missing = new TreeSet<>();
        // #{some.key} and #{some.key(args)} in templates (dynamic keys like #{'enum.X.' + ${v}} are skipped)
        scan(MAIN.resolve("resources/templates"), ".html", Pattern.compile("#\\{([A-Za-z][\\w.\\-]*)[}(]"), keys, missing);
        // #messages.msg('key') inside ${...} expressions
        scan(MAIN.resolve("resources/templates"), ".html", Pattern.compile("#messages\\.msg\\('([\\w.\\-]+)'"), keys, missing);
        // Msg.t("key" ... ) and Msg.orElse("key" ...) in Java
        scan(MAIN.resolve("java"), ".java", Pattern.compile("Msg\\.(?:t|orElse)\\(\"([\\w.\\-]*\\w)\""), keys, missing);
        // message = "{key}" in Bean Validation annotations (the {min}/{max} of Hibernate are not keys)
        scan(MAIN.resolve("java"), ".java", Pattern.compile("message\\s*=\\s*\"\\{([a-z][\\w.\\-]*\\.[\\w.\\-]+)}\""), keys, missing);
        assertThat(missing).as("keys used but not in messages.properties").isEmpty();
    }

    @Test
    void everyEnumHasALabel() throws IOException {
        Set<String> keys = load("messages.properties").stringPropertyNames();
        Set<String> missing = new TreeSet<>();
        Pattern enumDecl = Pattern.compile("public enum (\\w+)\\s*\\{([^;}]*)");
        try (Stream<Path> files = Files.walk(MAIN.resolve("java/et/epl/entity/enums"))) {
            for (Path f : files.filter(x -> x.toString().endsWith(".java")).toList()) {
                Matcher m = enumDecl.matcher(Files.readString(f));
                if (m.find()) {
                    for (String v : m.group(2).replaceAll("//.*|/\\*(?s).*?\\*/", "").split(",")) {
                        String value = v.trim();
                        if (value.matches("[A-Z][A-Z0-9_]*") && !keys.contains("enum." + m.group(1) + "." + value)) {
                            missing.add("enum." + m.group(1) + "." + value);
                        }
                    }
                }
            }
        }
        assertThat(missing).isEmpty();
    }

    private static void scan(Path root, String ext, Pattern p, Set<String> keys, Set<String> missing) throws IOException {
        try (Stream<Path> files = Files.walk(root)) {
            for (Path f : files.filter(x -> x.toString().endsWith(ext)).toList()) {
                Matcher m = p.matcher(Files.readString(f));
                while (m.find()) {
                    if (!keys.contains(m.group(1))) {
                        missing.add(m.group(1) + "  <- " + root.relativize(f));
                    }
                }
            }
        }
    }
}
