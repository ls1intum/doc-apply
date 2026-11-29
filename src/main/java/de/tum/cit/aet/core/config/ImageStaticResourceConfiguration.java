package de.tum.cit.aet.core.config;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.CacheControl;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Configuration for serving static image files from the file system.
 * Images are served directly from disk for better performance and browser
 * caching. Job banners and default images are public, because anyone browsing job listings sees them;
 * they are cached for 30 days, also by CDNs and proxies, and revalidated with the server once expired.
 */
@Configuration
public class ImageStaticResourceConfiguration implements WebMvcConfigurer {

    @Value("${aet.storage.image-root:/storage/images}")
    private String imageRoot;

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        Path imagePath = Paths.get(imageRoot).toAbsolutePath().normalize();

        registry
            .addResourceHandler("/images/**")
            .addResourceLocations("file:" + imagePath.toString() + "/")
            .setCacheControl(CacheControl.maxAge(Duration.ofDays(30)).cachePublic().mustRevalidate());
    }
}
