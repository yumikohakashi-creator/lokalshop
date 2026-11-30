package com.example.lokalshop.repository;

import com.example.lokalshop.model.Barang;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

// [ABSTRACTION] Menggunakan 'interface' untuk menyembunyikan detail teknis query SQL ke PostgreSQL
// [INHERITANCE] Mewarisi seluruh method CRUD bawaan dari induk JpaRepository
// [GENERICS / PARAMETRIC POLYMORPHISM] Mengikat interface ini khusus untuk entitas Barang dengan Primary Key tipe Integer
public interface BarangRepository extends JpaRepository<Barang, Integer> {
    List<Barang> findByStatusListing(String statusListing);
    List<Barang> findByStatusListingAndNamaBarangContainingIgnoreCase(String statusListing, String keyword);
    List<Barang> findByStatusListingAndKondisiBarang(String statusListing, String kondisiBarang);
}