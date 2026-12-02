package com.motogear.dropshopback.config;

import com.motogear.dropshopback.config.global.ConfigController;
import com.motogear.dropshopback.config.global.ConfigService;
import com.motogear.dropshopback.shop.order.service.OrderService;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Comprueba que las rutas de administración exigen un usuario con rol ADMIN
 * y que falsificar la cabecera Origin ya no basta para entrar.
 */
@WebMvcTest(controllers = {OrderAdminController.class, ConfigController.class})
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
        verify(orderService, never()).listAllOrdersByStatus(any());
    }

    @Test
    void clienteNormalNoVePedidosDeAdmin() throws Exception {
        mvc.perform(get("/api/orders/admin/status/PAID")
                        .header("Origin", ADMIN_ORIGIN)
                        .with(user("cliente@example.com").roles("USER")))
                .andExpect(status().isForbidden());
        verify(orderService, never()).listAllOrdersByStatus(any());
    }

    @Test
    void adminVePedidos() throws Exception {
        when(orderService.listAllOrdersByStatus(OrderStatus.PAID)).thenReturn(List.of());
        mvc.perform(get("/api/orders/admin/status/PAID")
                        .header("Origin", ADMIN_ORIGIN)
                        .with(user("admin@motogear.es").roles("ADMIN")))
                .andExpect(status().isOk());
        verify(orderService).listAllOrdersByStatus(OrderStatus.PAID);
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
