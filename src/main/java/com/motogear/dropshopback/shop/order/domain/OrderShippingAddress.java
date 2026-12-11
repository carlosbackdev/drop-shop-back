package com.motogear.dropshopback.shop.order.domain;

import com.motogear.dropshopback.shop.checkout.domain.Checkout;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

@Embeddable
public record OrderShippingAddress(
        @Column(name = "shipping_name", length = 120) String customerName,
        @Column(name = "shipping_email", length = 150) String customerEmail,
        @Column(name = "shipping_address", length = 255) String address,
        @Column(name = "shipping_city", length = 120) String city,
        @Column(name = "shipping_country", length = 120) String country,
        @Column(name = "shipping_postal_code", length = 20) String postalCode,
        @Column(name = "shipping_phone", length = 25) String phoneNumber) {

    public static OrderShippingAddress from(Checkout checkout) {
        return new OrderShippingAddress(checkout.getCustomerName(), checkout.getCustomerEmail(),
                checkout.getAddress(), checkout.getCity(), checkout.getCountry(),
                checkout.getPostalCode(), checkout.getPhoneNumber());
    }
}
