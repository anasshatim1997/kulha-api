package ma.kulha.identity.interfaces.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import ma.kulha.support.RecordingNotificationApi;
import ma.kulha.support.TestNotificationConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

@SpringBootTest
@ActiveProfiles("test")
@TestPropertySource(properties = "app.rate-limit.enabled=true")
@Import(TestNotificationConfig.class)
class AuthResendRateLimitIntegrationTest {

    @Autowired
    WebApplicationContext context;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    RecordingNotificationApi emails;

    MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        jdbc.sql("DELETE FROM identity.users").update();
        emails.clear();
    }

    private int resend(String email) throws Exception {
        return mvc.perform(post("/api/v1/auth/resend-verification")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\"}"))
                .andReturn().getResponse().getStatus();
    }

    @Test
    void resendVerificationReportsThePerAddressLimitForAnyAddress() throws Exception {
        String email = "limited@example.com";
        assertThat(resend(email)).isEqualTo(202);
        assertThat(resend(email)).isEqualTo(202);
        assertThat(resend(email)).isEqualTo(202);
        assertThat(resend(email)).isEqualTo(429);
        assertThat(emails.sent()).isEmpty();
    }
}
