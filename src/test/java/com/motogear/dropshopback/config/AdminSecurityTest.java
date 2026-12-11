package com.motogear.dropshopback.config;

import com.motogear.dropshopback.config.global.ConfigController;
import com.motogear.dropshopback.config.global.ConfigService;
import com.motogear.dropshopback.common.messages.service.ShipmentEmailService;
import com.motogear.dropshopback.shop.checkout.repository.CheckoutRepository;
import com.motogear.dropshopback.shop.lead.repository.LeadRepository;
import com.motogear.dropshopback.shop.order.dto.OrderResponse;
import com.motogear.dropshopback.shop.order.repository.OrderRepository;
import com.motogear.dropshopback.shop.order.service.AdminOrderQuery;
import com.motogear.dropshopback.shop.order.service.OrderService;
import com.motogear.dropshopback.users.domain.User;
import com.motogear.dropshopback.users.dtd.AdminUserSummary;
import com.motogear.dropshopback.users.repository.UserRepository;
import com.motogear.dropshopback.users.web.AdminUserController;
import com.motogear.dropshopback.shop.order.domain.OrderStatus;
import com.motogear.dropshopback.shop.order.web.OrderAdminController;
import com.motogear.dropshopback.users.components.JwtTokenProvider;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultMatcher;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Comprueba que las rutas de administración exigen un usuario con rol ADMIN
 * y que falsificar la cabecera Origin ya no basta para entrar.
 */
@WebMvcTest(controllers = {OrderAdminController.class, ConfigController.class, AdminUserController.class})
@Import(SecurityConfig.class)
@TestPropertySource(properties = {
        "scraping.api.url=http://localhost:3001",
        "front.url=https://motogear.es",
        "front.url.www=https://www.motogear.es",
        "front.admin.security.url=https://admin.motogear.es"
})
class AdminSecurityTest {

    private static final String ADMIN_ORIGIN = "https://admin.motogear.es";
    private static final String STORE_ORIGIN = "https://motogear.es";

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private OrderService orderService;
    @MockitoBean
    private AdminOrderQuery orderQuery;
    @MockitoBean
    private ShipmentEmailService shipmentEmailService;
    @MockitoBean
    private UserRepository userRepository;
    @MockitoBean
    private CheckoutRepository checkoutRepository;
    @MockitoBean
    private OrderRepository orderRepository;
    @MockitoBean
    private LeadRepository leadRepository;
    @MockitoBean
    private ConfigService configService;
    @MockitoBean
    private JwtTokenProvider jwtTokenProvider;
    @MockitoBean
    private UserDetailsService userDetailsService;

    /** Sin sesión, Spring devuelve 401 o 403 según la configuración: los dos significan "denegado". */
    private static ResultMatcher denied() {
        return result -> assertThat(result.getResponse().getStatus()).isIn(401, 403);
    }

    @Test
    void anonimoConOriginDeAdminFalsificadoNoVePedidos() throws Exception {
        mvc.perform(get("/api/orders/admin/status/PAID").header("Origin", ADMIN_ORIGIN))
                .andExpect(denied());
        verify(orderQuery, never()).byStatus(any());
    }

    @Test
    void clienteNormalNoVePedidosDeAdmin() throws Exception {
        mvc.perform(get("/api/orders/admin/status/PAID")
                        .header("Origin", ADMIN_ORIGIN)
                        .with(user("cliente@example.com").roles("USER")))
                .andExpect(status().isForbidden());
        verify(orderQuery, never()).byStatus(any());
    }

    @Test
    void adminVePedidos() throws Exception {
        User customer = User.builder().id(10L).fullName("Clienta MotoGear").email("cliente@example.com").build();
        var order = OrderResponse.builder().id(15L).userId(customer.getId()).status(OrderStatus.PAID).build();
        when(orderQuery.byStatus(OrderStatus.PAID)).thenReturn(
                List.of(new AdminOrderQuery.OrderSummary(order, AdminUserSummary.from(customer))));
        mvc.perform(get("/api/orders/admin/status/PAID")
                        .header("Origin", ADMIN_ORIGIN)
                        .with(user("admin@motogear.es").roles("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(15))
                .andExpect(jsonPath("$[0].customer.email").value("cliente@example.com"));
    }

    @Test
    void clienteNormalNoVeFichaDeClientes() throws Exception {
        mvc.perform(get("/api/users/admin/42").header("Origin", ADMIN_ORIGIN)
                        .with(user("cliente@example.com").roles("USER")))
                .andExpect(status().isForbidden());
        verify(userRepository, never()).findById(any());
    }

    @Test
    void fichaDeClienteSoloDevuelveDatosDePerfil() throws Exception {
        var customer = User.builder().id(42L).fullName("Clienta MotoGear").email("cliente@example.com")
                .password("hash").firebaseUid("firebase-private-id").build();
        when(userRepository.findById(42L)).thenReturn(Optional.of(customer));
        mvc.perform(get("/api/users/admin/42").with(user("admin@motogear.es").roles("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.customer.email").value("cliente@example.com"))
                .andExpect(jsonPath("$.customer.password").doesNotExist())
                .andExpect(jsonPath("$.customer.firebaseUid").doesNotExist())
                .andExpect(jsonPath("$.orders").isArray())
                .andExpect(jsonPath("$.addresses").isArray())
                .andExpect(jsonPath("$.inquiries").isArray());
    }

    @Test
    void elAdminMarcaEnviadoConUrlYActivaLaNotificacion() throws Exception {
        mvc.perform(patch("/api/orders/admin/15/status")
                        .with(user("admin@motogear.es").roles("ADMIN"))
                        .contentType("application/json")
                        .content("""
                                {"status":"SHIPPED","trackingUrl":"https://carrier.example/15"}
                                """))
                .andExpect(status().isOk());

        var calls = org.mockito.Mockito.inOrder(orderService, shipmentEmailService);
        calls.verify(orderService).shipWithTracking(15L, "https://carrier.example/15", null);
        calls.verify(shipmentEmailService).sendPending(15L);
    }

    @Test
    void anonimoNoCambiaElMargenDeBeneficio() throws Exception {
        mvc.perform(put("/api/config/profit-margin").param("percentage", "1").header("Origin", STORE_ORIGIN))
                .andExpect(denied());
        verify(configService, never()).updateProfitMargin(any());
    }

    @Test
    void adminCambiaElMargenDeBeneficio() throws Exception {
        mvc.perform(put("/api/config/profit-margin")
                        .param("percentage", "30")
                        .header("Origin", ADMIN_ORIGIN)
                        .with(user("admin@motogear.es").roles("ADMIN")))
                .andExpect(status().isOk());
        verify(configService).updateProfitMargin(new BigDecimal("30"));
    }

    @Test
    void laTiendaSigueLeyendoElMargen() throws Exception {
        when(configService.getProfitMargin()).thenReturn(new BigDecimal("30"));
        mvc.perform(get("/api/config/profit-margin").header("Origin", STORE_ORIGIN))
                .andExpect(status().isOk());
    }

    @Test
    void clienteNoPuedeMarcarSuPedidoComoPagado() throws Exception {
        mvc.perform(patch("/api/orders/1/status")
                        .header("Origin", STORE_ORIGIN)
                        .contentType("application/json")
                        .content("{\"status\":\"PAID\"}")
                        .with(user("cliente@example.com").roles("USER")))
                .andExpect(status().isForbidden());
    }
}
