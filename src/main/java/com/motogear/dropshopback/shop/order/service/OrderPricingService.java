package com.motogear.dropshopback.shop.order.service;

import com.motogear.dropshopback.shop.catalog.domain.Product;
import com.motogear.dropshopback.shop.catalog.repository.ProductRepository;
import com.motogear.dropshopback.shop.catalog.service.ProductAvailabilityService;
import com.motogear.dropshopback.shop.shaded.domain.CartShaded;
import com.motogear.dropshopback.shop.shaded.repository.CartShadedRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.List;

@Service
@RequiredArgsConstructor
public class OrderPricingService {
    private static final BigDecimal FREE_SHIPPING_MINIMUM = new BigDecimal("50.00");
    private static final BigDecimal STANDARD_SHIPPING = new BigDecimal("1.99");

    private final CartShadedRepository cartShadedRepository;
    private final ProductRepository productRepository;
    private final ProductAvailabilityService availabilityService;

    public Quote quote(List<Long> itemIds, Long userId) {
        List<CartShaded> items = cartShadedRepository.findAllById(itemIds);
        if (items.isEmpty() || items.size() != itemIds.size()
                || items.stream().anyMatch(item -> !userId.equals(item.getUserId()))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El pedido contiene artículos de carrito no válidos");
        }
        availabilityService.validateCartItems(items);

        List<Line> lines = items.stream().map(this::priceLine).toList();
        BigDecimal subtotal = lines.stream().map(Line::subtotal).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal configuredShipping = lines.stream().map(Line::shipping).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal shipping = subtotal.compareTo(FREE_SHIPPING_MINIMUM) >= 0
                ? BigDecimal.ZERO
                : configuredShipping.signum() > 0 ? configuredShipping : STANDARD_SHIPPING;
        return new Quote(lines, subtotal, shipping);
    }

    public BigDecimal legacyShipping(BigDecimal subtotal) {
        return subtotal.compareTo(FREE_SHIPPING_MINIMUM) >= 0 ? BigDecimal.ZERO : STANDARD_SHIPPING;
    }

    private Line priceLine(CartShaded item) {
        Product product = productRepository.findById(item.getProductId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Producto no encontrado"));
        BigDecimal unitPrice = product.getSellPrice() != null ? product.getSellPrice() : product.getBasePrice();
        if (unitPrice == null || unitPrice.signum() <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El producto no tiene un precio válido");
        }
        return new Line(item, product, unitPrice);
    }

    public record Quote(List<Line> lines, BigDecimal subtotal, BigDecimal shipping) {
        public BigDecimal total() {
            return subtotal.add(shipping);
        }
    }

    public record Line(CartShaded item, Product product, BigDecimal unitPrice) {
        BigDecimal subtotal() {
            return unitPrice.multiply(BigDecimal.valueOf(item.getQuantity()));
        }

        BigDecimal shipping() {
            BigDecimal cost = product.getShippingCost();
            return cost == null ? BigDecimal.ZERO : cost.max(BigDecimal.ZERO).multiply(BigDecimal.valueOf(item.getQuantity()));
        }
    }
}
