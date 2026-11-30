package com.example.lokalshop.repository;

import com.example.lokalshop.model.Pembayaran;
import com.example.lokalshop.model.Transaksi;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

// [ABSTRACTION & INHERITANCE] Interface pengelola persistensi objek escrow Pembayaran
public interface PembayaranRepository extends JpaRepository<Pembayaran, Integer> {
    // [OBJECT-ORIENTED QUERY] Parameter pencarian langsung memakai objek Transaksi dan mengembalikan Optional anti-null
    Optional<Pembayaran> findByTransaksi(Transaksi transaksi);
}