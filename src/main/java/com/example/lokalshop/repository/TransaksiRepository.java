package com.example.lokalshop.repository;

import com.example.lokalshop.model.Transaksi;
import org.springframework.data.jpa.repository.JpaRepository;

// [INHERITANCE & GENERICS] Mewarisi operasi CRUD standar untuk entitas Transaksi dari induk JpaRepository
public interface TransaksiRepository extends JpaRepository<Transaksi, Integer> {}