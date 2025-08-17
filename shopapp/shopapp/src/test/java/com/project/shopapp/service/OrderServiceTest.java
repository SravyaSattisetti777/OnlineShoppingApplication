package com.project.shopapp.service;

import com.project.shopapp.dto.PlaceOrderRequestDTO;
import com.project.shopapp.model.CartItem;
import com.project.shopapp.model.Order;
import com.project.shopapp.model.Product;
import com.project.shopapp.model.User;
import com.project.shopapp.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Collections;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class OrderServiceTest {

    @Mock
    private OrderRepository orderRepository;
    @Mock
    private OrderItemRepository orderItemRepository;
    @Mock
    private CartRepository cartRepository;
    @Mock
    private ProductRepository productRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private MockPaymentService mockPaymentService;
    @Mock
    private NotificationService notificationService;

    @InjectMocks
    private OrderService orderService;

    private User user;
    private Product product;
    private CartItem cartItem;
    private Order order;

    @BeforeEach
    void setUp() {
        user = new User();
        user.setId(1L);
        user.setName("Test User");
        user.setEmail("test@example.com");

        product = new Product();
        product.setId(10L);
        product.setName("Test Product");
        product.setPrice(100.0);
        product.setStock(10);

        cartItem = new CartItem();
        cartItem.setUser(user);
        cartItem.setProduct(product);
        cartItem.setQuantity(2);

        order = new Order();
        order.setId(100L);
        order.setUser(user);
        order.setStatus("PROCESSING");
        order.setTotalAmount(200.0); // Set total amount based on items
        order.setOrderItems(
                Collections.singletonList(new com.project.shopapp.model.OrderItem(1L, order, product, 2, 100.0)));
    }

    @Test
    void testPlaceOrder_Success() {
        PlaceOrderRequestDTO request = new PlaceOrderRequestDTO();
        request.setUserId(1L);
        request.setAddress("123 Test St");

        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(cartRepository.findByUserId(1L)).thenReturn(Collections.singletonList(cartItem));
        when(productRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(product));
        when(mockPaymentService.processPayment(anyLong(), anyDouble())).thenReturn(true);

        // FIX: Return the actual order being saved so it's not null or empty
        when(orderRepository.save(any(Order.class))).thenAnswer(invocation -> {
            Order orderToSave = invocation.getArgument(0);
            orderToSave.setId(101L); // Simulate the DB assigning an ID
            orderToSave.setOrderItems(Collections.emptyList()); // Avoid NPE in DTO conversion
            return orderToSave;
        });

        var orderResponse = orderService.placeOrder(request);

        assertNotNull(orderResponse);
        // Verify that the stock was correctly reduced
        assertEquals(8, product.getStock());
        verify(productRepository, times(1)).save(product);
        verify(cartRepository, times(1)).deleteByUserId(1L);
        verify(notificationService, times(1)).sendOrderConfirmation(any(Order.class));
    }

    @Test
    void testPlaceOrder_InsufficientStock() {
        product.setStock(1); // Not enough stock for quantity of 2
        PlaceOrderRequestDTO request = new PlaceOrderRequestDTO();
        request.setUserId(1L);

        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(cartRepository.findByUserId(1L)).thenReturn(Collections.singletonList(cartItem));
        when(productRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(product));

        Exception exception = assertThrows(RuntimeException.class, () -> {
            orderService.placeOrder(request);
        });

        assertEquals("Not enough stock for product: Test Product", exception.getMessage());
        verify(orderRepository, never()).save(any(Order.class));
    }

    @Test
    void testUpdateStatus_ToCancelled_Success() {
        when(orderRepository.findById(100L)).thenReturn(Optional.of(order));
        when(productRepository.save(any(Product.class))).thenReturn(product);
        // FIX: Add mock for the save operation to return the complete order object
        when(orderRepository.save(any(Order.class))).thenReturn(order);

        orderService.updateStatus(100L, "CANCELLED", "Customer request");

        // Verify stock is restored
        assertEquals(12, product.getStock());
        // Verify refund was processed with the correct total amount
        verify(mockPaymentService, times(1)).processRefund(1L, 200.0);
        verify(notificationService, times(1)).sendOrderStatusUpdate(order, "PROCESSING");
    }

    @Test
    void testUpdateStatus_FailsIfAlreadyDelivered() {
        order.setStatus("DELIVERED");
        when(orderRepository.findById(100L)).thenReturn(Optional.of(order));

        Exception exception = assertThrows(RuntimeException.class, () -> {
            orderService.updateStatus(100L, "CANCELLED", "Mistake");
        });

        assertEquals("Cannot change the status of an order that is already delivered or cancelled.",
                exception.getMessage());
        verify(mockPaymentService, never()).processRefund(anyLong(), anyDouble());
    }
}