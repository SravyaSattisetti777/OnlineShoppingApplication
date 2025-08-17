package com.project.shopapp.service;

import com.project.shopapp.model.User;
import com.project.shopapp.repository.CartRepository;
import com.project.shopapp.repository.OrderRepository;
import com.project.shopapp.repository.ProductReviewRepository;
import com.project.shopapp.repository.UserRepository;
import com.project.shopapp.repository.WishlistRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Collections;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    @Mock
    private UserRepository userRepository;
    @Mock
    private OrderRepository orderRepository;
    @Mock
    private PasswordEncoder passwordEncoder;

    // Mocks for all repositories used in the deleteUser method
    @Mock
    private CartRepository cartRepository;
    @Mock
    private WishlistRepository wishlistRepository;
    @Mock
    private ProductReviewRepository reviewRepository;

    @InjectMocks
    private UserService userService;

    private User user;
    private User admin;

    @BeforeEach
    void setUp() {
        user = new User();
        user.setId(1L);
        user.setName("Test User");
        user.setRole("USER");
        user.setActive(true);

        admin = new User();
        admin.setId(2L);
        admin.setName("Admin User");
        admin.setRole("ADMIN");
        admin.setActive(true);
    }

    @Test
    void testGetUserById_Success() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        var userDto = userService.getUserById(1L);
        assertNotNull(userDto);
        assertEquals("Test User", userDto.getName());
    }

    @Test
    void testUpdateUserRole_AdminCannotBeChanged() {
        when(userRepository.findById(2L)).thenReturn(Optional.of(admin));
        // Add mock for the admin count check in the service
        when(userRepository.countByRole("ADMIN")).thenReturn(1L);

        Exception exception = assertThrows(RuntimeException.class, () -> {
            userService.updateUserRole(2L, "USER");
        });

        // FIX: Update the expected error message to match the service logic
        assertEquals("Cannot change role: This is the last administrator account.", exception.getMessage());
        verify(userRepository, never()).save(any(User.class));
    }

    @Test
    void testDeleteUser_Success() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(orderRepository.findByUserIdOrderByCreatedAtDesc(1L)).thenReturn(Collections.emptyList());

        assertDoesNotThrow(() -> userService.deleteUser(1L));

        verify(cartRepository).deleteByUserId(1L);
        verify(wishlistRepository).deleteByUserId(1L);
        verify(reviewRepository).deleteByUserId(1L);
        verify(userRepository).deleteById(1L);
    }

    @Test
    void testGetUserById_NotFound() {
        when(userRepository.findById(99L)).thenReturn(Optional.empty());

        Exception exception = assertThrows(RuntimeException.class, () -> {
            userService.getUserById(99L);
        });

        assertEquals("User not found", exception.getMessage());
    }

    @Test
    void testUpdateUserRole_Success() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(userRepository.save(any(User.class))).thenReturn(user);

        var updatedUser = userService.updateUserRole(1L, "ADMIN");

        assertNotNull(updatedUser);
        assertEquals("ADMIN", updatedUser.getRole());
        verify(userRepository).save(user);
    }

    @Test
    void testToggleUserStatus_AdminCannotBeDisabled() {
        when(userRepository.findById(2L)).thenReturn(Optional.of(admin));

        Exception exception = assertThrows(RuntimeException.class, () -> {
            userService.toggleUserStatus(2L);
        });

        assertEquals("Admin account cannot be disabled.", exception.getMessage());
        verify(userRepository, never()).save(any(User.class));
    }

    @Test
    void testDeleteUser_AdminCannotBeDeleted() {
        when(userRepository.findById(2L)).thenReturn(Optional.of(admin));

        Exception exception = assertThrows(RuntimeException.class, () -> {
            userService.deleteUser(2L);
        });

        assertEquals("Admin accounts cannot be deleted.", exception.getMessage());
        verify(userRepository, never()).deleteById(anyLong());
    }

    @Test
    void testDeleteUser_FailsIfOrdersExist() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(orderRepository.findByUserIdOrderByCreatedAtDesc(1L))
                .thenReturn(Collections.singletonList(new com.project.shopapp.model.Order()));

        Exception exception = assertThrows(RuntimeException.class, () -> {
            userService.deleteUser(1L);
        });

        assertEquals("Cannot delete user: This user has existing orders.", exception.getMessage());
        verify(userRepository, never()).deleteById(anyLong());
    }
}