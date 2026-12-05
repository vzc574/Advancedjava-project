package et.epl.service;

import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.context.support.ResourceBundleMessageSource;

import java.nio.charset.StandardCharsets;

/**
 * Translated texts for services and controllers (flash messages, business rule errors):
 * {@code Msg.t("error.club.notFound")} or {@code Msg.t("squad.flash.photoSaved", name)}.
 * <p>
 * Keys and texts are in messages.properties (English) and messages_am.properties (Amharic). The language is the one of
 * the current request (cookie / ?lang=am, see I18nConfig). Arguments are inserted as text ({0}, {1} ...), so numbers
 * keep the format the caller gave them (ETB 25,000, #1234). In the texts a single quote is written twice: club''s.
 * <p>
 * Spring sets the MessageSource at start-up; unit tests without Spring read messages.properties directly.
 */
public final class Msg {

    private static volatile MessageSource source;

    private Msg() {
    }

    /** Called once by I18nConfig with Spring's MessageSource. */
    public static void use(MessageSource messageSource) {
        source = messageSource;
    }

    public static String t(String key, Object... args) {
        Object[] text = new Object[args.length];
        for (int i = 0; i < args.length; i++) {
            text[i] = args[i] == null ? "" : String.valueOf(args[i]);
        }
        return messageSource().getMessage(key, text, LocaleContextHolder.getLocale());
    }

    /** Like {@link #t} but always in English: PDF files, whose built-in fonts have no Ethiopic letters (Stage 15A). */
    public static String en(String key, Object... args) {
        Object[] text = new Object[args.length];
        for (int i = 0; i < args.length; i++) {
            text[i] = args[i] == null ? "" : String.valueOf(args[i]);
        }
        return messageSource().getMessage(key, text, java.util.Locale.ENGLISH);
    }

    /** The text of the key, or {@code fallback} when the key does not exist (enum labels, optional texts). */
    public static String orElse(String key, String fallback) {
        return messageSource().getMessage(key, null, fallback, LocaleContextHolder.getLocale());
    }

    private static MessageSource messageSource() {
        MessageSource s = source;
        if (s == null) {
            synchronized (Msg.class) {
                if (source == null) {
                    source = standalone();
                }
                s = source;
            }
        }
        return s;
    }

    /** The same settings as spring.messages.* in application.properties. */
    public static ResourceBundleMessageSource standalone() {
        ResourceBundleMessageSource m = new ResourceBundleMessageSource();
        m.setBasename("messages");
        m.setDefaultEncoding(StandardCharsets.UTF_8.name());
        m.setFallbackToSystemLocale(false);
        m.setAlwaysUseMessageFormat(true);
        return m;
    }
}
