package et.epl.config;

import et.epl.service.Msg;
import org.springframework.context.MessageSource;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;
import org.springframework.web.servlet.LocaleResolver;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.i18n.CookieLocaleResolver;
import org.springframework.web.servlet.i18n.LocaleChangeInterceptor;

import java.time.Duration;
import java.util.Locale;

/**
 * Languages: English (default) and Amharic. The choice is kept in the cookie EPL_LANG (1 year) and changed with
 * ?lang=en or ?lang=am on any page (the EN / አማ switch in the header).
 * Texts: messages.properties / messages_am.properties (UTF-8), used by templates (#{...}), Msg.t(...) and
 * Bean Validation (message = "{key}").
 */
@Configuration
public class I18nConfig implements WebMvcConfigurer {

    public static final Locale AMHARIC = Locale.forLanguageTag("am");

    public I18nConfig(MessageSource messageSource) {
        Msg.use(messageSource);
    }

    @Bean
    public LocaleResolver localeResolver() {
        CookieLocaleResolver r = new CookieLocaleResolver("EPL_LANG");
        r.setDefaultLocale(Locale.ENGLISH);
        r.setCookieMaxAge(Duration.ofDays(365));
        r.setCookieHttpOnly(true);
        r.setCookieSameSite("Lax");
        return r;
    }

    @Bean
    public LocaleChangeInterceptor localeChangeInterceptor() {
        LocaleChangeInterceptor i = new LocaleChangeInterceptor();
        i.setParamName("lang");
        i.setIgnoreInvalidLocale(true);
        return i;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new SupportedLanguageInterceptor());
        registry.addInterceptor(localeChangeInterceptor());
    }

    /** Validation messages "{key}" come from messages.properties too. */
    @Bean
    public LocalValidatorFactoryBean validator(MessageSource messageSource) {
        LocalValidatorFactoryBean v = new LocalValidatorFactoryBean();
        v.setValidationMessageSource(messageSource);
        return v;
    }
}
