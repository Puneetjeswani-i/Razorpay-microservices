package com.puneetjeswani.razorpay.payment_service.repository;

import com.puneetjeswani.razorpay.payment_service.entity.Refund;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface RefundRepository extends JpaRepository<Refund, UUID> {
}
