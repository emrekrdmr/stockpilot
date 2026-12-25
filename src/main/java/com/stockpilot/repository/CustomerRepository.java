package com.stockpilot.repository;

import com.stockpilot.entity.Customer;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface CustomerRepository extends JpaRepository<Customer, Long> {

    Optional<Customer> findByTaxNo(String taxNo);

    List<Customer> findByActiveTrue();
}
