package com.example.lokalshop.repository;

import com.example.lokalshop.model.CodPoint;
import org.springframework.data.jpa.repository.JpaRepository;

// [PURE INHERITANCE & CODE REUSE] Mewarisi langsung seluruh operasi CRUD dari JpaRepository<CodPoint, Integer>
public interface CodPointRepository extends JpaRepository<CodPoint, Integer> {}