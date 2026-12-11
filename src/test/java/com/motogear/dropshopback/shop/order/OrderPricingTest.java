package com.motogear.dropshopback.shop.order;

import com.motogear.dropshopback.config.StripeProperties;
import com.motogear.dropshopback.shop.catalog.domain.Product;
import com.motogear.dropshopback.shop.catalog.repository.ProductRepository;
import com.motogear.dropshopback.shop.catalog.service.ProductAvailabilityService;
import com.motogear.dropshopback.shop.checkout.repository.CheckoutRepository;
import com.motogear.dropshopback.shop.order.domain.Order;
import com.motogear.dropshopback.shop.order.dto.CreateOrderRequest;
import com.motogear.dropshopback.shop.order.dto.OrderResponse;
import com.motogear.dropshopback.shop.order.repository.OrderRepository;
import com.motogear.dropshopback.shop.order.service.OrderPricingService;
import com.motogear.dropshopback.shop.order.service.OrderService;
import com.motogear.dropshopback.shop.payment.service.StripePaymentService;
import com.motogear.dropshopback.shop.shaded.domain.CartShaded;
import com.motogear.dropshopback.shop.shaded.repository.CartShadedRepository;
import com.motogear.dropshopback.users.service.UserService;
import com.stripe.model.checkout.Session;
import com.stripe.param.checkout.SessionCreateParams;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

class OrderPricingTest {
    private static final long CUSTOMER = 7L;
    private static final List<Long> ITEM_IDS = List.of(12L);

    private final CartShadedRepository cart = mock(CartShadedRepository.class);
    private final ProductRepository products = mock(ProductRepository.class);
    private final OrderRepository orders = mock(OrderRepository.class);
    private final OrderPricingService pricing = new OrderPricingService(
            cart, products, mock(ProductAvailabilityService.class));

    @BeforeEach
    void prepareCart() {
        when(cart.findAllById(ITEM_IDS)).thenReturn(
                List.of(CartShaded.builder().id(12L).userId(CUSTOMER).productId(4L).quantity(1).build()));
    }

    @Test
    void usesTheConfiguredShippingAndSendsTheSameTotalToStripe() throws Exception {
        useProduct("49.90", "5.00");
        when(orders.save(any(Order.class))).thenAnswer(call -> {
            Order order = call.getArgument(0);
            order.setId(42L);
            return order;
        });
        var orderService = new OrderService(orders, mock(CheckoutRepository.class), mock(UserService.class), pricing);
        var request = new CreateOrderRequest();
        request.setCheckoutId(9L);
        request.setCartShadedItemIds(ITEM_IDS);
        request.setTotal(new BigDecimal("51.89"));

        Order order = orderService.createOrderBySystem(request, CUSTOMER);
        assertThat(order.getShippingCost()).isEqualByComparingTo("5.00");
        assertThat(order.getTotal()).isEqualByComparingTo("54.90");

        var checkoutOrders = mock(OrderService.class);
        when(checkoutOrders.getOrderForCheckout(42L)).thenReturn(OrderResponse.from(order));
        var stripeProperties = new StripeProperties();
        stripeProperties.setCheckoutSuccessUrl("https://example.test/success");
        stripeProperties.setCheckoutCancelUrl("https://example.test/order");
        var payments = new StripePaymentService(stripeProperties, checkoutOrders, pricing);
        var sentParams = new AtomicReference<SessionCreateParams>();

        // The shipping price can change in the catalog after the customer opens their order.
        useProduct("49.90", "6.00");
        try (var stripe = mockStatic(Session.class)) {
            stripe.when(() -> Session.create(any(SessionCreateParams.class))).thenAnswer(call -> {
                sentParams.set(call.getArgument(0));
                var session = new Session();
                session.setUrl("https://checkout.stripe.test/session");
                return session;
            });
            assertThat(payments.createCheckoutSession(42L)).isEqualTo("https://checkout.stripe.test/session");
        }
        assertThat(sentParams.get().getLineItems())
                .extracting(line -> line.getPriceData().getUnitAmount())
                .containsExactly(4990L, 500L);
    }

    @Test
    void preservesFreeShippingAndTheStandardFallback() {
        useProduct("50.00", "5.00");
        assertThat(pricing.quote(ITEM_IDS, CUSTOMER).shipping()).isEqualByComparingTo("0.00");
        useProduct("49.90", "0.00");
        assertThat(pricing.quote(ITEM_IDS, CUSTOMER).shipping()).isEqualByComparingTo("1.99");
    }

    private void useProduct(String price, String shipping) {
        Product product = new Product();
        product.setId(4L);
        product.setName("Ordenador de a bordo");
        product.setSellPrice(new BigDecimal(price));
        product.setShippingCost(new BigDecimal(shipping));
        when(products.findById(4L)).thenReturn(Optional.of(product));
    }
}
