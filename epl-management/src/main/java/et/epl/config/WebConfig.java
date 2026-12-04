package et.epl.config;

import et.epl.service.ImageStorageService;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.CacheControl;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.concurrent.TimeUnit;

/**
 * Serves uploaded images: /uploads/players/x.jpg -> {app.upload-dir}/public/players/x.jpg
 * Only the "public" folder is served. Receipts are in "private" and go through a controller.
 */
@Configuration
public class WebConfig implements WebMvcConfigurer {

    private final ImageStorageService storage;

    public WebConfig(ImageStorageService storage) {
        this.storage = storage;
    }

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        registry.addResourceHandler(ImageStorageService.PUBLIC_URL_PREFIX + "**")
                .addResourceLocations(storage.getPublicRoot().toUri().toString())
                // file names are random UUIDs and never change, so browsers may cache them
                .setCacheControl(CacheControl.maxAge(30, TimeUnit.DAYS).cachePublic());
    }
}
