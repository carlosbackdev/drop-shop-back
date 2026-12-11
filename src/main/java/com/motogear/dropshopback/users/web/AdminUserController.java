package com.motogear.dropshopback.users.web;

import com.motogear.dropshopback.shop.checkout.repository.CheckoutRepository;
import com.motogear.dropshopback.shop.lead.domain.Lead;
import com.motogear.dropshopback.shop.lead.repository.LeadRepository;
import com.motogear.dropshopback.shop.order.domain.OrderShippingAddress;
import com.motogear.dropshopback.shop.order.dto.OrderResponse;
import com.motogear.dropshopback.shop.order.repository.OrderRepository;
import com.motogear.dropshopback.users.domain.User;
import com.motogear.dropshopback.users.dtd.AdminUserSummary;
import com.motogear.dropshopback.users.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@RestController
@RequestMapping("/api/users/admin")
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminUserController {
    private final UserRepository userRepository;
    private final CheckoutRepository checkoutRepository;
    private final OrderRepository orderRepository;
    private final LeadRepository leadRepository;

    @GetMapping
    public CustomerPage list(@RequestParam(defaultValue = "") String search,
                                       @RequestParam(defaultValue = "0") int page) {
        if (page < 0 || search.length() > 150) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Búsqueda o página no válida");
        }
        String term = search.strip();
        PageRequest pagination = PageRequest.of(page, 25, Sort.by(Sort.Direction.DESC, "createdAt", "id"));
        Page<AdminUserSummary> customers = userRepository
                .findByFullNameContainingIgnoreCaseOrEmailContainingIgnoreCase(term, term, pagination)
                .map(AdminUserSummary::from);
        return new CustomerPage(customers.getContent(), customers.getTotalElements(),
                customers.getTotalPages(), customers.isLast());
    }

    @GetMapping("/{id}")
    public CustomerDetail detail(@PathVariable Long id) {
        User customer = userRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Usuario no encontrado"));
        List<OrderShippingAddress> addresses = checkoutRepository.findByUserId(id).stream()
                .map(OrderShippingAddress::from).distinct().toList();
        List<OrderResponse> orders = orderRepository.findByUserIdOrderByCreatedAtDescIdDesc(id).stream()
                .map(OrderResponse::from).toList();
        List<Lead> inquiries = leadRepository.findByEmailIgnoreCaseOrderByCreatedAtDesc(customer.getEmail());
        return new CustomerDetail(AdminUserSummary.from(customer), addresses, orders, inquiries);
    }

    public record CustomerPage(List<AdminUserSummary> content, long totalElements, int totalPages, boolean last) {}

    public record CustomerDetail(AdminUserSummary customer, List<OrderShippingAddress> addresses,
                                 List<OrderResponse> orders, List<Lead> inquiries) {}
}
