package de.tum.cit.aet.core.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.Filter;
import jakarta.servlet.FilterRegistration;
import jakarta.servlet.Servlet;
import jakarta.servlet.ServletRegistration;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.mock.web.MockServletContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tech.jhipster.config.JHipsterConstants;
import tech.jhipster.config.JHipsterProperties;

/**
 * Unit tests for the {@link WebConfigurer} class.
 */
class WebConfigurerTest {

    private WebConfigurer webConfigurer;

    private MockEnvironment env;

    private JHipsterProperties props;

    @BeforeEach
    public void setup() {
        MockServletContext servletContext = spy(new MockServletContext());
        doReturn(mock(FilterRegistration.Dynamic.class)).when(servletContext).addFilter(anyString(), any(Filter.class));
        doReturn(mock(ServletRegistration.Dynamic.class)).when(servletContext).addServlet(anyString(), any(Servlet.class));

        env = new MockEnvironment();
        props = new JHipsterProperties();

        webConfigurer = new WebConfigurer(env, props);
    }

    // ===== SERVLET CONTAINER CUSTOMIZATION =====
    @Nested
    class ServletContainerCustomizationTests {

        @Test
        void shouldCustomizeServletContainer() throws Exception {
            env.setActiveProfiles(JHipsterConstants.SPRING_PROFILE_PRODUCTION);
            TomcatServletWebServerFactory container = new TomcatServletWebServerFactory();
            webConfigurer.customize(container);
            //TODO: Check why this is necessary
            //assertThat(container.getMimeMappings().get("abs")).isEqualTo("audio/x-mpeg");
            assertThat(container.getSettings().getMimeMappings().get("html")).isEqualTo("text/html;charset=utf-8");
            assertThat(container.getSettings().getMimeMappings().get("json")).isEqualTo("text/html;charset=utf-8");
            if (container.getSettings().getDocumentRoot() != null) {
                Path actual = container.getSettings().getDocumentRoot().toPath().toRealPath();
                Path expected = Path.of("build", "resources", "main", "static").toAbsolutePath().toRealPath();
                assertThat(Files.isSameFile(actual, expected)).isTrue();
            }
        }
    }

    // ===== CORS FILTER BEHAVIOR =====
    @Nested
    class CorsFilterBehaviorTests {

        @Test
        void shouldCorsFilterOnApiPath() throws Exception {
            props.getCors().setAllowedOrigins(Collections.singletonList("other.domain.com"));
            props.getCors().setAllowedMethods(Arrays.asList("GET", "POST", "PUT", "DELETE"));
            props.getCors().setAllowedHeaders(Collections.singletonList("*"));
            props.getCors().setMaxAge(1800L);
            props.getCors().setAllowCredentials(true);

            MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new WebConfigurerTestController())
                .addFilters(webConfigurer.corsFilter())
                .build();

            mockMvc
                .perform(
                    options("/api/test-cors")
                        .header(HttpHeaders.ORIGIN, "other.domain.com")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST")
                )
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "other.domain.com"))
                .andExpect(header().string(HttpHeaders.VARY, "Origin"))
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_METHODS, "GET,POST,PUT,DELETE"))
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_CREDENTIALS, "true"))
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_MAX_AGE, "1800"));

            mockMvc
                .perform(get("/api/test-cors").header(HttpHeaders.ORIGIN, "other.domain.com"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "other.domain.com"));
        }

        @Test
        void shouldCorsFilterOnOtherPath() throws Exception {
            props.getCors().setAllowedOrigins(Collections.singletonList("*"));
            props.getCors().setAllowedMethods(Arrays.asList("GET", "POST", "PUT", "DELETE"));
            props.getCors().setAllowedHeaders(Collections.singletonList("*"));
            props.getCors().setMaxAge(1800L);
            props.getCors().setAllowCredentials(true);

            MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new WebConfigurerTestController())
                .addFilters(webConfigurer.corsFilter())
                .build();

            mockMvc
                .perform(get("/test/test-cors").header(HttpHeaders.ORIGIN, "other.domain.com"))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN));
        }

        @ParameterizedTest(name = "allowed origins {0}")
        @NullAndEmptySource
        void shouldCorsFilterDeactivatedForMissingAllowedOrigins(List<String> allowedOrigins) throws Exception {
            props.getCors().setAllowedOrigins(allowedOrigins);

            MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new WebConfigurerTestController())
                .addFilters(webConfigurer.corsFilter())
                .build();

            mockMvc
                .perform(get("/api/test-cors").header(HttpHeaders.ORIGIN, "other.domain.com"))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN));
        }
    }
}
