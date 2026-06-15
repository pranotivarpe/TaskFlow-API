package com.taskflow.service;

import com.taskflow.dto.request.LoginRequest;
import com.taskflow.dto.request.RegisterRequest;
import com.taskflow.dto.response.AuthResponse;
import com.taskflow.dto.response.UserResponse;
import com.taskflow.entity.User;
import com.taskflow.exception.ResourceNotFoundException;
import com.taskflow.repository.UserRepository;
import com.taskflow.security.JwtService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private JwtService jwtService;

    @InjectMocks
    private AuthService authService;

    private User alice;
    private RegisterRequest registerRequest;
    private LoginRequest loginRequest;

    @BeforeEach
    void setUp() {
        alice = User.builder()
                .id(1L)
                .name("Alice")
                .email("alice@test.com")
                .passwordHash("hashed_alice123")
                .build();

        registerRequest = new RegisterRequest();
        registerRequest.setName("Alice");
        registerRequest.setEmail("alice@test.com");
        registerRequest.setPassword("alice123");

        loginRequest = new LoginRequest();
        loginRequest.setEmail("alice@test.com");
        loginRequest.setPassword("alice123");
    }

    // ─── register ────────────────────────────────────────────────────────────

    @Test
    void register_newEmail_savesUserAndReturnsToken() {
        when(userRepository.existsByEmail("alice@test.com")).thenReturn(false);
        when(passwordEncoder.encode("alice123")).thenReturn("hashed_alice123");
        when(userRepository.save(any(User.class))).thenReturn(alice);
        when(jwtService.generateToken(alice)).thenReturn("jwt.token.value");

        AuthResponse response = authService.register(registerRequest);

        assertThat(response.getToken()).isEqualTo("jwt.token.value");
        assertThat(response.getType()).isEqualTo("Bearer");
        assertThat(response.getEmail()).isEqualTo("alice@test.com");
        assertThat(response.getName()).isEqualTo("Alice");
        verify(userRepository).save(any(User.class));
        verify(passwordEncoder).encode("alice123");
    }

    @Test
    void register_duplicateEmail_throwsRuntimeExceptionAndNeverSaves() {
        when(userRepository.existsByEmail("alice@test.com")).thenReturn(true);

        assertThatThrownBy(() -> authService.register(registerRequest))
                .isInstanceOf(RuntimeException.class)
                .hasMessage("Email is already registered");

        // save must never be called when email already exists
        verify(userRepository, never()).save(any());
    }

    @Test
    void register_passwordIsHashed_notStoredAsPlainText() {
        when(userRepository.existsByEmail("alice@test.com")).thenReturn(false);
        when(passwordEncoder.encode("alice123")).thenReturn("hashed_alice123");
        when(userRepository.save(any(User.class))).thenReturn(alice);
        when(jwtService.generateToken(alice)).thenReturn("token");

        authService.register(registerRequest);

        // Capture what was saved — the password field must be the encoded version
        verify(passwordEncoder).encode("alice123");
        verify(userRepository).save(argThat(u -> u.getPasswordHash().equals("hashed_alice123")));
    }

    // ─── login ────────────────────────────────────────────────────────────────

    @Test
    void login_correctCredentials_returnsToken() {
        when(userRepository.findByEmail("alice@test.com")).thenReturn(Optional.of(alice));
        when(passwordEncoder.matches("alice123", "hashed_alice123")).thenReturn(true);
        when(jwtService.generateToken(alice)).thenReturn("jwt.token.value");

        AuthResponse response = authService.login(loginRequest);

        assertThat(response.getToken()).isEqualTo("jwt.token.value");
        assertThat(response.getEmail()).isEqualTo("alice@test.com");
        assertThat(response.getId()).isEqualTo(1L);
    }

    @Test
    void login_wrongPassword_throwsRuntimeException() {
        when(userRepository.findByEmail("alice@test.com")).thenReturn(Optional.of(alice));
        when(passwordEncoder.matches("wrongpass", "hashed_alice123")).thenReturn(false);

        loginRequest.setPassword("wrongpass");

        assertThatThrownBy(() -> authService.login(loginRequest))
                .isInstanceOf(RuntimeException.class)
                .hasMessage("Invalid email or password");
    }

    @Test
    void login_unknownEmail_throwsRuntimeException() {
        when(userRepository.findByEmail("ghost@test.com")).thenReturn(Optional.empty());

        loginRequest.setEmail("ghost@test.com");

        assertThatThrownBy(() -> authService.login(loginRequest))
                .isInstanceOf(RuntimeException.class)
                .hasMessage("Invalid email or password");
    }

    // ─── getProfile ───────────────────────────────────────────────────────────

    @Test
    void getProfile_existingUser_returnsUserResponse() {
        when(userRepository.findByEmail("alice@test.com")).thenReturn(Optional.of(alice));

        UserResponse profile = authService.getProfile("alice@test.com");

        assertThat(profile.getId()).isEqualTo(1L);
        assertThat(profile.getName()).isEqualTo("Alice");
        assertThat(profile.getEmail()).isEqualTo("alice@test.com");
    }

    @Test
    void getProfile_unknownUser_throwsResourceNotFoundException() {
        when(userRepository.findByEmail("ghost@test.com")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> authService.getProfile("ghost@test.com"))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("User not found");
    }
}
