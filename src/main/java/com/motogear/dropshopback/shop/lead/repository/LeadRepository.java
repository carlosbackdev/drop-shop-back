package com.motogear.dropshopback.shop.lead.repository;

import com.motogear.dropshopback.shop.lead.domain.Lead;
import com.motogear.dropshopback.shop.lead.domain.LeadSource;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface LeadRepository extends JpaRepository<Lead, Long> {

    Optional<Lead> findByEmailIgnoreCaseAndProductSlugAndSourceNot(String email, String productSlug, LeadSource source);

    List<Lead> findAllByOrderByCreatedAtDesc();

    List<Lead> findByEmailIgnoreCaseOrderByCreatedAtDesc(String email);

    List<Lead> findByProductSlugOrderByCreatedAtDesc(String productSlug);
}
