package com.big4.dsatracker.controller;

import com.big4.dsatracker.entity.AppUser;
import com.big4.dsatracker.repository.AppUserRepository;
import com.big4.dsatracker.security.JwtService;
import com.big4.dsatracker.security.SecurityConfig;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

// Runs the real security filter chain + JWT service against AuthController,
// with the user store mocked, to verify login/registration and that protected
// URLs reject anonymous requests.
@WebMvcTest({AuthController.class, PageController.class})
@Import({SecurityConfig.class, JwtService.class})
class AuthControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @MockBean
    private AppUserRepository userRepository;

    @MockBean
    private UserDetailsService userDetailsService;

    private static final String CREDS = """
            { "username": "alice", "password": "secret123" }
            """;

    @BeforeEach
    void setUp() {
        String hash = passwordEncoder.encode("secret123");
        when(userDetailsService.loadUserByUsername(anyString())).thenAnswer(inv -> {
            if (!"alice".equals(inv.getArgument(0))) throw new UsernameNotFoundException("nope");
            return User.withUsername("alice").password(hash).roles("USER").build();
        });
    }

    @Test
    void login_withValidCredentials_returnsTokenAndSetsCookie() throws Exception {
        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(CREDS))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.username").value("alice"))
                .andExpect(cookie().httpOnly("AUTH_TOKEN", true));
    }

    @Test
    void login_withWrongPassword_returns401() throws Exception {
        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{ \"username\": \"alice\", \"password\": \"wrongpass\" }"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("Invalid username or password"));
    }

    @Test
    void login_withInvalidBody_returns400() throws Exception {
        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{ \"username\": \"\", \"password\": \"x\" }"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void register_newUser_storesHashedPasswordAndReturns201() throws Exception {
        when(userRepository.existsByUsername("bob")).thenReturn(false);

        mockMvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{ \"username\": \"bob\", \"password\": \"password1\" }"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.token").isNotEmpty());

        verify(userRepository).save(argThat((AppUser u) ->
                u.getUsername().equals("bob") && passwordEncoder.matches("password1", u.getPassword())));
    }

    @Test
    void register_existingUsername_returns409() throws Exception {
        when(userRepository.existsByUsername("alice")).thenReturn(true);

        mockMvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content(CREDS))
                .andExpect(status().isConflict());
        verify(userRepository, never()).save(any());
    }

    @Test
    void protectedApi_withoutToken_returns401() throws Exception {
        mockMvc.perform(get("/api/auth/me"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/progress/dsa"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/questions/java"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void protectedApi_withInvalidToken_returns401() throws Exception {
        mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer not.a.real.token"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void protectedApi_withBearerToken_isAllowed() throws Exception {
        String token = loginAndGetToken();
        mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("alice"));
    }

    @Test
    void protectedPage_withoutToken_redirectsToLogin() throws Exception {
        mockMvc.perform(get("/dsa"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
    }

    @Test
    void protectedPage_withAuthCookie_isServed() throws Exception {
        String token = loginAndGetToken();
        mockMvc.perform(get("/dsa").cookie(new jakarta.servlet.http.Cookie("AUTH_TOKEN", token)))
                .andExpect(status().isOk());
    }

    @Test
    void notesApi_requiresLogin_andJavaPageLoadsNotesScript() throws Exception {
        mockMvc.perform(get("/api/notes/java")).andExpect(status().isUnauthorized());

        String token = loginAndGetToken();
        mockMvc.perform(get("/java").cookie(new jakarta.servlet.http.Cookie("AUTH_TOKEN", token)))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString(
                        "<script src=\"/notes/notes.js\" data-tracker=\"java\" defer>")));
    }

    @Test
    void practicePage_requiresLogin_andRenders() throws Exception {
        mockMvc.perform(get("/practice"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
        mockMvc.perform(get("/api/practice/sessions"))
                .andExpect(status().isUnauthorized());

        String token = loginAndGetToken();
        mockMvc.perform(get("/practice").cookie(new jakarta.servlet.http.Cookie("AUTH_TOKEN", token)))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("id=\"viewSetup\"")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("/api/practice/sessions")));
    }

    @Test
    void systemDesignPage_requiresLogin_andRendersWithTabAndChatWindow() throws Exception {
        mockMvc.perform(get("/system-design"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));

        String token = loginAndGetToken();
        mockMvc.perform(get("/system-design").cookie(new jakarta.servlet.http.Cookie("AUTH_TOKEN", token)))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("data-path=\"/system-design\"")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("const TRACKER = \"system-design\"")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("/ai-chat/ai-chat.js")));
    }

    @Test
    void loginPage_isPublic() throws Exception {
        mockMvc.perform(get("/login")).andExpect(status().isOk());
    }

    @Test
    void logout_clearsCookie() throws Exception {
        mockMvc.perform(post("/api/auth/logout"))
                .andExpect(status().isNoContent())
                .andExpect(cookie().maxAge("AUTH_TOKEN", 0));
    }

    private String loginAndGetToken() throws Exception {
        String body = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON).content(CREDS))
                .andReturn().getResponse().getContentAsString();
        JsonNode json = objectMapper.readTree(body);
        return json.get("token").asText();
    }
}
